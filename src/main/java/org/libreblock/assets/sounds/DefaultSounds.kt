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

package org.libreblock.assets.sounds

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.file.ZipAssetsManager
import org.libreblock.assets.resource.ResourcePackDownload
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.URI

object DefaultSounds {
    private const val URL = "https://github.com/360900/LibreBlock/releases/download/sounds-1/libreblock-sounds-1.zip"
    private const val SIZE = 48_904_131L
    private const val SHA256 = "8b7ffb0c5c0c2852144272970a8a9aa8c85a00bfd7923ff03383dbb11e9999de"

    private val download = ResourcePackDownload(SIZE, SHA256, FileAssetsTypes.SOUNDS)

    fun pack(): AssetsManager? {
        return try {
            download.path { URI.create(URL).toURL().openStream() }?.let { ZipAssetsManager(it.toFile()) }
        } catch (error: Throwable) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Failed to load the default sounds: $error" }
            null
        }
    }
}
