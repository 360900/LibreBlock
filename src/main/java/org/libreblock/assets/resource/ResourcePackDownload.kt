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

package org.libreblock.assets.resource

import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.assets.util.HashTypes
import org.libreblock.assets.util.PathUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

class ResourcePackDownload(
    private val size: Long,
    private val sha512: String,
    private val type: String = FileAssetsTypes.RESOURCE_PACK,
) {
    init {
        require(sha512.length == HashTypes.SHA512.length) { "Invalid sha512: $sha512" }
    }

    @Volatile
    private var verified: Path? = null

    fun path(source: () -> InputStream): Path? {
        verified?.let { return it }
        synchronized(this) {
            verified?.let { return it }

            val file = PathUtil.getAssetsPath(sha512, type)
            if (verify(file)) {
                verified = file
                return file
            }

            return try {
                val actual = FileAssetsUtil.save(source(), type, compress = false, hash = HashTypes.SHA512)
                if (actual != sha512) {
                    PathUtil.getAssetsPath(actual, type).toFile().delete()
                    Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Default resource pack hash mismatch (expected=$sha512, actual=$actual)" }
                    return null
                }
                if (!verify(file)) {
                    return null
                }
                verified = file
                file
            } catch (error: Throwable) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Failed to download the default resource pack: $error" }
                null
            }
        }
    }

    private fun verify(file: Path): Boolean {
        if (!file.toFile().isFile) {
            return false
        }
        if (Files.size(file) != size) {
            file.toFile().delete()
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Default resource pack size mismatch (expected=$size)" }
            return false
        }
        if (!FileAssetsUtil.verify(sha512, type, lazy = false, compress = false)) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Default resource pack hash mismatch (expected=$sha512)" }
            return false
        }
        return true
    }
}
