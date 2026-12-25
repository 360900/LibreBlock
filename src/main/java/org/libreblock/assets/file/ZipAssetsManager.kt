/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.util.FileAssetsUtil.normalizePath
import org.libreblock.assets.util.FileAssetsUtil.toAssetName
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream

/**
 * Assets-manager that just reads a zip file and provides all files in it
 * Probably a resource pack
 */
open class ZipAssetsManager(
    private val open: () -> ZipInputStream,
    canUnload: Boolean = true,
    val prefix: String = AssetsManager.DEFAULT_ASSETS_PREFIX,
    name: String = "zip",
) : FileAssetsManager(canUnload, name) {

    constructor(file: File, canUnload: Boolean = true, prefix: String = AssetsManager.DEFAULT_ASSETS_PREFIX) : this({ ZipInputStream(FileInputStream(file)) }, canUnload, prefix, file.name)
    constructor(path: String, canUnload: Boolean = true, prefix: String = AssetsManager.DEFAULT_ASSETS_PREFIX) : this(File(path), canUnload, prefix)

    /** The bundled assets are shared by every session: a second load at the same time waits for the first. */
    @Synchronized
    override fun load(latch: AbstractLatch?) {
        if (loaded) return
        open().use { stream ->
            while (true) {
                val entry = stream.nextEntry ?: break
                if (entry.isDirectory) continue
                push(entry.name, stream)
            }
        }
        loaded = true
    }

    open fun push(name: String, stream: ZipInputStream) {
        when (name) {
            "pack.png" -> image = stream.readAll(false)
            "pack.mcmeta" -> properties = stream.readJson(false)
            else -> {
                val identifier = name.normalizePath().toAssetName(prefix = prefix) ?: return
                assets[identifier] = stream.readAll(false)
            }
        }
    }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? {
        return if (path in assets) this else null
    }
}
