/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer.server

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import java.nio.file.Files
import java.nio.file.Path

/**
 * The files a starting server empties and writes anew before it opens the world, as they were before the launch: `server.properties` and the
 * mods' configuration. Only the world has a lock, so a server ended that early may leave them cut off.
 */
class LaunchFiles private constructor(private val directory: Path, private val contents: Map<Path, ByteArray?>?) {

    /** Puts every file back; only for a server that ended. The mod loader's cache may hold a cut off jar and is made again by the next start. */
    fun restore() {
        if (contents == null) return // unknown what was there
        for (file in files(directory) ?: emptyList()) if (file !in contents) ignoreAll { Files.deleteIfExists(file) }
        for ((file, bytes) in contents) {
            if (bytes == null) continue
            ignoreAll {
                if (Files.isRegularFile(file) && Files.readAllBytes(file).contentEquals(bytes)) return@ignoreAll
                ServerFiles.write(if (Files.exists(file)) file.toRealPath() else file, bytes)
            }
        }
        ignoreAll { directory.resolve(MOD_CACHE).toFile().deleteRecursively() }
    }

    companion object {
        const val CONFIG = "config"
        const val MOD_CACHE = ".fabric/processedMods"

        /** Larger configuration files are left alone. */
        const val LIMIT = 4L shl 20

        fun keep(directory: Path): LaunchFiles {
            ignoreAll { ServerFiles.finished(directory.resolve(ServerFiles.PROPERTIES)) }
            return LaunchFiles(directory, files(directory)?.associateWith { file ->
                ignoreAll { if (Files.size(file) > LIMIT) null else Files.readAllBytes(file) }
            })
        }

        /** Null if the folder can not be read. */
        private fun files(directory: Path): List<Path>? {
            val properties = listOf(directory.resolve(ServerFiles.PROPERTIES)).filter { Files.isRegularFile(it) }
            val config = directory.resolve(CONFIG)
            if (!Files.isDirectory(config)) return properties
            val configs = ignoreAll { Files.walk(config).use { files -> files.filter { Files.isRegularFile(it) }.toList() } } ?: return null
            return properties + configs
        }
    }
}
