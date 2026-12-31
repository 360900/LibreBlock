/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.pack

import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.NavigableSet
import java.util.TreeSet
import java.util.zip.ZipFile
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/** The files of one pack (or one of its overlays): root files and `assets/<namespace>/<path>`, `data/` for data packs */
interface PackResources : AutoCloseable {
    val name: String

    /** null when the pack provides any namespace it is asked for */
    val namespaces: Set<String>?

    fun root(file: String): ByteArray?

    fun read(namespace: String, path: String): ByteArray?

    fun has(namespace: String, path: String) = read(namespace, path) != null

    /** Every copy this pack holds, bottom to top; only merged legacy managers hold more than one */
    fun readAll(namespace: String, path: String): List<ByteArray> = listOfNotNull(read(namespace, path))

    /** Paths (relative to the namespace) of every file under [directory] */
    fun list(namespace: String, directory: String): List<String>

    fun provides(namespace: String) = namespaces?.contains(namespace) ?: true

    override fun close() = Unit

    companion object {
        private val NAMESPACE = Regex("[a-z0-9_.-]+")
        private val SEGMENT = Regex("[-._a-z0-9]+")
        private val PATH = Regex("[a-z0-9/._-]*")

        fun validNamespace(namespace: String): Boolean {
            if (NAMESPACE.matches(namespace)) return true
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Ignoring invalid namespace $namespace" }
            return false
        }

        fun validUnpackedPath(path: String) = path.split('/').all { it.isNotEmpty() && it != "." && it != ".." && SEGMENT.matches(it) }

        fun validPath(path: String) = PATH.matches(path)
    }
}

/** Skips listed files whose path is not a valid identifier path, with one warning per [pack] */
class ListedPaths(private val pack: String) {
    @Volatile
    private var warned = false

    fun valid(path: String): Boolean {
        if (PackResources.validPath(path)) return true
        if (!warned) {
            warned = true
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Skipping files of $pack whose path is not a valid identifier path, such as $path" }
        }
        return false
    }
}

class DirectoryPackResources(val root: Path, override val name: String = root.name, type: PackType = PackType.RESOURCES) : PackResources {
    private val assets = root.resolve(type.folder)
    private val listed = ListedPaths(name)

    override val namespaces: Set<String> by lazy {
        if (!assets.isDirectory()) return@lazy emptySet()
        Files.list(assets).use { stream -> stream.filter { it.isDirectory() }.map { it.name }.filter { PackResources.validNamespace(it) }.toList().toSet() }
    }

    override fun root(file: String): ByteArray? = root.resolve(file).takeIf { it.isRegularFile() }?.let { Files.readAllBytes(it) }

    private fun file(namespace: String, path: String): Path? {
        if (!PackResources.validUnpackedPath(path)) return null
        return assets.resolve(namespace).resolve(path).takeIf { it.isRegularFile() }
    }

    override fun has(namespace: String, path: String) = file(namespace, path) != null

    override fun read(namespace: String, path: String): ByteArray? = file(namespace, path)?.let { Files.readAllBytes(it) }

    override fun list(namespace: String, directory: String): List<String> {
        val base = assets.resolve(namespace)
        val start = if (directory.isEmpty()) base else base.resolve(directory)
        if (!start.isDirectory()) return emptyList()
        return Files.walk(start).use { stream ->
            stream.filter { it.isRegularFile(LinkOption.NOFOLLOW_LINKS) }.map { base.relativize(it).joinToString("/") }.filter { listed.valid(it) }.toList()
        }
    }
}

class ZipPackResources(private val zip: ZipFile, private val prefix: String = "", override val name: String = File(zip.name).name, private val owner: Boolean = true, private val type: PackType = PackType.RESOURCES) : PackResources {

    constructor(file: Path, type: PackType = PackType.RESOURCES) : this(ZipFile(file.toFile()), type = type)

    private val listed = ListedPaths(name)

    /** The names of the files below the type's folder, sorted so that those of a directory follow each other */
    private val files: NavigableSet<String> by lazy {
        val assets = "$prefix${type.folder}/"
        zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith(assets) }.mapTo(TreeSet()) { it.name }
    }

    override val namespaces: Set<String> by lazy {
        val result = LinkedHashSet<String>()
        val assets = "$prefix${type.folder}/"
        for (entry in zip.entries()) {
            if (!entry.name.startsWith(assets)) continue
            val namespace = entry.name.substring(assets.length).substringBefore('/', "")
            if (namespace.isEmpty() || namespace in result) continue
            if (PackResources.validNamespace(namespace)) result += namespace
        }
        result
    }

    fun holds(directory: String) = zip.entries().asSequence().any { it.name.startsWith("$prefix$directory/") }

    fun overlay(directory: String) = ZipPackResources(zip, "$prefix$directory/", "$name/$directory", false, type)

    override fun root(file: String): ByteArray? = zip.getEntry(prefix + file)?.takeUnless { it.isDirectory }?.let { entry -> zip.getInputStream(entry).use { it.readBytes() } }

    override fun has(namespace: String, path: String) = zip.getEntry("$prefix${type.folder}/$namespace/$path")?.isDirectory == false

    override fun read(namespace: String, path: String) = root("${type.folder}/$namespace/$path")

    override fun list(namespace: String, directory: String): List<String> {
        val base = "$prefix${type.folder}/$namespace/"
        val start = if (directory.isEmpty()) base else "$base$directory/"
        val result = mutableListOf<String>()
        for (name in files.tailSet(start)) {
            if (!name.startsWith(start)) break
            val path = name.substring(base.length)
            if (listed.valid(path)) result += path
        }
        return result
    }

    override fun close() {
        if (owner) zip.close()
    }
}

/** A pack with its active overlays: the last overlay is checked first, the pack root last */
class OverlayPackResources(private val root: PackResources, private val overlays: List<PackResources>) : PackResources {
    private val order = overlays.asReversed() + root
    override val name get() = root.name

    override val namespaces: Set<String>? by lazy {
        val result = LinkedHashSet<String>()
        for (resources in order) result += resources.namespaces ?: return@lazy null
        result
    }

    override fun root(file: String) = root.root(file)

    override fun has(namespace: String, path: String) = order.any { it.has(namespace, path) }

    override fun read(namespace: String, path: String): ByteArray? {
        for (resources in order) return resources.read(namespace, path) ?: continue
        return null
    }

    override fun list(namespace: String, directory: String) = order.flatMapTo(LinkedHashSet()) { it.list(namespace, directory) }.toList()

    override fun close() {
        for (resources in order) resources.close()
    }
}

/** Wraps a legacy assets manager (the vanilla assets) as a pack that may provide any namespace */
class AssetsManagerPackResources(val manager: AssetsManager, override val name: String = "vanilla", override val namespaces: Set<String>? = null) : PackResources {
    private val listed = ListedPaths(name)

    override fun root(file: String): ByteArray? = manager.getOrNull(ResourceLocation("minecraft", file))?.use { it.readBytes() }

    override fun has(namespace: String, path: String) = manager.getAssetsManager(ResourceLocation(namespace, path)) != null

    override fun read(namespace: String, path: String): ByteArray? = manager.getOrNull(ResourceLocation(namespace, path))?.use { it.readBytes() }

    override fun readAll(namespace: String, path: String) = (manager.getAllOrNull(ResourceLocation(namespace, path)) ?: emptyList()).map { stream -> stream.use { it.readBytes() } }.asReversed()

    /** As [readAll], each copy with the manager it is from. */
    fun readSources(namespace: String, path: String): List<Pair<AssetsManager, ByteArray>> {
        val location = ResourceLocation(namespace, path)
        return manager.packs().flatMap { source -> source.getAllOrNull(location)?.map { stream -> Pair(source, stream.use { it.readBytes() }) } ?: emptyList() }.asReversed()
    }

    override fun list(namespace: String, directory: String) = manager.list(directory).filter { it.namespace == namespace && listed.valid(it.path) }.map { it.path }
}

object PackResourcesOpener {

    fun open(file: Path, metadata: PackMetadata?): PackResources {
        val type = metadata?.type ?: PackType.RESOURCES
        val root = if (file.isDirectory()) DirectoryPackResources(file, type = type) else ZipPackResources(file, type)
        val overlays = metadata?.activeOverlays() ?: emptyList()
        if (overlays.isEmpty()) return root
        return OverlayPackResources(root, overlays.map { directory ->
            val exists = if (root is ZipPackResources) root.holds(directory) else file.resolve(directory).isDirectory()
            if (!exists) PackWarnings.warn(file, "Pack $file has no folder for its overlay $directory")
            if (root is ZipPackResources) root.overlay(directory) else DirectoryPackResources(file.resolve(directory).normalize(), "${file.name}/$directory", type)
        })
    }
}
