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

package org.libreblock.assets.file

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.ListedPaths
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.util.FileAssetsUtil.normalizePath
import org.libreblock.assets.util.FileAssetsUtil.toAssetName
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** The files of a zip like [ZipAssetsManager], but only their names stay in memory: each one is read from the file when asked for. */
open class LazyZipAssetsManager(
    private val file: File,
    private val canUnload: Boolean = true,
    val prefix: String = AssetsManager.DEFAULT_ASSETS_PREFIX,
) : AssetsManager {
    private val listed = ListedPaths(file.name)
    private var zip: ZipFile? = null
    private val entries: MutableMap<ResourceLocation, Any> = LinkedHashMap()
    final override var loaded = false
        private set
    final override var image: ByteArray? = null
        private set
    final override var properties: AssetsManagerProperties? = null
        private set
    override val namespaces: Set<String> get() = entries.keys.mapTo(HashSet()) { it.namespace }

    /** The content an entry is replaced with, read once at load; null keeps the entry in the file */
    protected open fun replace(name: String, stream: () -> InputStream): ByteArray? = null

    override fun load(latch: AbstractLatch?) {
        check(!loaded) { "Already loaded!" }
        val zip = ZipFile(file)
        for (entry in zip.entries()) {
            if (entry.isDirectory) continue
            when (entry.name) {
                "pack.png" -> image = zip.getInputStream(entry).use { it.readBytes() }
                "pack.mcmeta" -> properties = zip.getInputStream(entry).use { it.readJson(false) }
                else -> {
                    val identifier = entry.name.normalizePath().toAssetName(prefix = prefix) ?: continue
                    entries[identifier] = replace(entry.name) { zip.getInputStream(entry) } ?: entry
                }
            }
        }
        this.zip = zip
        loaded = true
    }

    private fun read(path: ResourceLocation): ByteArray? = when (val entry = entries[path]) {
        is ByteArray -> entry
        is ZipEntry -> zip?.getInputStream(entry)?.use { it.readBytes() }
        else -> null
    }

    override fun get(path: ResourceLocation): InputStream = ByteArrayInputStream(read(path) ?: throw FileNotFoundException("Can not find asset $path"))

    override fun getOrNull(path: ResourceLocation): InputStream? = ByteArrayInputStream(read(path) ?: return null)

    override fun list(directory: String) = entries.keys.filter { it.path.startsWith("$directory/") && listed.valid(it.path) }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> = entries.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) && listed.valid(it.path) }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in entries) this else null

    override fun unload() {
        if (!canUnload) return
        zip?.close()
        zip = null
        entries.clear()
        loaded = false
    }
}
