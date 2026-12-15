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

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.TreeMap
import java.util.UUID
import kotlin.io.path.isDirectory
import kotlin.io.path.name

enum class PackSource(val key: String?) {
    FOLDER(null),
    BUILT_IN("pack.source.builtin"),
    SERVER("pack.source.server"),
    WORLD("pack.source.world"),
    FEATURE("pack.source.feature"),
    ;
}

enum class PackPosition { TOP, BOTTOM }

/** A game text key used as pack title or description */
data class PackText(val key: String)

data class KnownPack(val namespace: String, val id: String, val version: String)

class Pack(
    val id: String,
    /** A [PackText] or literal text */
    val title: Any,
    val source: PackSource,
    val required: Boolean,
    val position: PackPosition,
    val fixed: Boolean,
    val known: KnownPack?,
    val metadata: PackMetadata,
    val opener: () -> PackResources,
) {
    val compatibility get() = metadata.compatibility
    val description get() = metadata.description

    fun open() = opener()

    override fun toString() = id
}

fun interface PackSourceProvider {
    fun discover(consumer: (Pack) -> Unit)
}

class PackRepository(private val sources: List<PackSourceProvider>) {
    @Volatile
    var available: Map<String, Pack> = emptyMap()
        private set

    @Volatile
    var selected: List<Pack> = emptyList()
        private set

    val selectedIds get() = selected.map { it.id }

    operator fun get(id: String) = available[id]

    private fun discover(): Map<String, Pack> {
        val packs = TreeMap<String, Pack>()
        for (source in sources) source.discover { packs[it.id] = it }
        return packs
    }

    @Synchronized
    fun refresh() {
        available = discover()
        selected = rebuild(selectedIds)
    }

    /** Discover and rebuild off to the side; the caller publishes it with [adopt] once ownership is confirmed. */
    @Synchronized
    internal fun stageRefresh(): PackRepository {
        val stage = PackRepository(sources)
        stage.available = discover()
        stage.selected = stage.rebuild(selectedIds)
        return stage
    }

    /** Stage the recovery refresh off-thread, without changing a selection that may have moved on. */
    internal fun refreshedDefaults() = PackRepository(sources).apply { refresh() }

    @Synchronized
    internal fun adopt(refreshed: PackRepository) {
        available = refreshed.available
        selected = refreshed.selected
    }

    @Synchronized
    internal fun restore(available: Map<String, Pack>, selected: List<Pack>) {
        this.available = available
        this.selected = selected
    }

    @Synchronized
    fun select(ids: Collection<String>) {
        selected = rebuild(ids)
    }

    /** Puts a pack at the very top, ignoring every ordering rule */
    @Synchronized
    fun addTop(id: String): Boolean {
        val pack = available[id] ?: return false
        if (pack in selected) return false
        selected = selected + pack
        return true
    }

    @Synchronized
    fun remove(id: String): Boolean {
        val pack = selected.find { it.id == id } ?: return false
        selected = selected - pack
        return true
    }

    fun rebuild(ids: Collection<String>): List<Pack> {
        val result = ArrayList<Pack>()
        for (id in ids) {
            val pack = available[id] ?: continue
            if (pack !in result) result += pack
        }
        for (pack in available.values) {
            if (pack.required && pack !in result) insert(result, pack)
        }
        return result
    }

    companion object {

        fun insert(list: MutableList<Pack>, pack: Pack) {
            if (pack.position == PackPosition.BOTTOM) {
                var index = 0
                while (index < list.size && list[index].fixed && list[index].position == PackPosition.BOTTOM) index++
                list.add(index, pack)
                return
            }
            var index = list.size
            while (index > 0 && list[index - 1].fixed && list[index - 1].position == PackPosition.TOP) index--
            list.add(index, pack)
        }
    }
}

object PackSources {
    const val VANILLA = "vanilla"
    const val PROGRAMMER_ART = "programmer_art"
    const val HIGH_CONTRAST = "high_contrast"
    const val FOLDER_PREFIX = "file/"
    const val SERVER_PREFIX = "server/"
    const val GAME_VERSION = "26.4"

    val VANILLA_METADATA = PackMetadata(PackText("resourcePack.vanilla.description"), FormatRange(PackFormat.GAME, PackFormat(PackFormat.GAME.major, PackFormat.OPEN)))

    /** LibreBlock's own built-in packs, the folder `resourcepacks/` of the program's files (data/resource-packs rule 3); null when it is missing */
    fun ownRoot(): Path? {
        val uri = PackSources::class.java.getResource("/resourcepacks/$HIGH_CONTRAST/pack.mcmeta")?.toURI() ?: return null
        if (uri.scheme == "jar") runCatching { FileSystems.newFileSystem(uri, emptyMap<String, Any>()) }
        return Path.of(uri).parent.parent
    }

    fun builtInTitle(id: String): Any = when (id) {
        PROGRAMMER_ART -> PackText("resourcePack.programmer_art.name")
        HIGH_CONTRAST -> PackText("resourcePack.high_contrast.name")
        else -> id
    }

    private fun readMetadata(file: Path, type: PackType): PackMetadata? = try {
        PackResourcesOpener.open(file, null).use { PackMetadata.read(it.root("pack.mcmeta"), file.toString(), type) }
    } catch (error: Exception) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read pack $file: $error" }
        null
    }

    fun filePack(id: String, title: Any, file: Path, source: PackSource, required: Boolean, position: PackPosition, fixed: Boolean, known: KnownPack?, type: PackType = PackType.RESOURCES): Pack? {
        val metadata = readMetadata(file, type) ?: return null
        return Pack(id, title, source, required, position, fixed, known, metadata) { PackResourcesOpener.open(file, metadata) }
    }

    /** The vanilla pack; its contents are supplied by the assets loader */
    fun vanilla(opener: () -> PackResources) = Pack(VANILLA, PackText("resourcePack.vanilla.name"), PackSource.BUILT_IN, true, PackPosition.BOTTOM, false, KnownPack("minecraft", "core", GAME_VERSION), VANILLA_METADATA, opener)

    fun scan(folder: Path, detector: PackDetector, consumer: (String, Path) -> Unit) {
        if (!folder.isDirectory()) return
        val entries = try {
            Files.list(folder).use { it.toList() }
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not list packs in $folder: $error" }
            return
        }
        for (entry in entries) {
            val path = detector.detect(entry) ?: continue
            consumer(entry.name, path)
        }
    }

    /** Built-in packs: vanilla and every pack below the given roots, later roots replacing earlier ones */
    fun builtIn(vanilla: Pack, roots: List<Path>, detector: PackDetector) = PackSourceProvider { consumer ->
        consumer(vanilla)
        for (root in roots) {
            scan(root, detector) { name, path ->
                val id = name.removeSuffix(".zip")
                filePack(id, builtInTitle(id), path, PackSource.BUILT_IN, false, PackPosition.TOP, false, KnownPack("minecraft", id, GAME_VERSION))?.let(consumer)
            }
        }
    }

    fun folder(folder: Path, detector: PackDetector) = PackSourceProvider { consumer ->
        try {
            Files.createDirectories(folder)
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not create $folder: $error" }
        }
        scan(folder, detector) { name, path ->
            filePack(FOLDER_PREFIX + name, name, path, PackSource.FOLDER, false, PackPosition.TOP, false, null)?.let(consumer)
        }
    }

    fun serverId(serial: Int, uuid: UUID) = SERVER_PREFIX + String.format(Locale.ROOT, "%08X", serial) + "/" + uuid
}
