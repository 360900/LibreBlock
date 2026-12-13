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
import org.libreblock.assets.util.HashTypes.Companion.hashType
import org.libreblock.assets.util.PathUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

class ResourcePackDownload(
    private val size: Long,
    private val hash: String,
    private val type: String = FileAssetsTypes.RESOURCE_PACK,
    private val log: (LogLevels, String) -> Unit = { level, message -> Log.log(LogMessageType.ASSETS, level, message) },
) {
    private val hashType = hash.hashType

    @Volatile
    private var verified: Path? = null
    private val failures: MutableSet<String> = mutableSetOf()

    fun path(source: () -> InputStream): Path? {
        verified?.let { return it }
        synchronized(this) {
            verified?.let { return it }

            val file = PathUtil.getAssetsPath(hash, type)
            if (verify(file)) {
                verified = file
                return file
            }

            return try {
                val actual = FileAssetsUtil.save(source(), type, compress = false, hash = hashType)
                if (actual != hash) {
                    PathUtil.getAssetsPath(actual, type).toFile().delete()
                    Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Asset hash mismatch (expected=$hash, actual=$actual)" }
                    return null
                }
                if (!verify(file)) {
                    return null
                }
                verified = file
                file
            } catch (error: Throwable) {
                val message = "Failed to download asset: $error"
                log(if (failures.add(message)) LogLevels.WARN else LogLevels.VERBOSE, message)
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
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Asset size mismatch (expected=$size)" }
            return false
        }
        if (!FileAssetsUtil.verify(hash, type, lazy = false, compress = false)) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Asset hash mismatch (expected=$hash)" }
            return false
        }
        return true
    }
}
