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

package org.libreblock.config

import org.libreblock.singleplayer.CrashHandler
import org.libreblock.singleplayer.process.ServerProcess
import org.libreblock.singleplayer.server.ServerFiles
import java.io.IOException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** Closes what earlier versions left open to other users: reports, logs, the command history and the management secrets of the worlds. New files are created closed. */
object PrivateFiles {
    private val FOLDERS = listOf("debug", "dumps", "logs")
    private val WORLD_FOLDERS = listOf(ServerProcess.LOGS, ServerProcess.CRASH_REPORTS, CrashHandler.CRASH_DIR)

    /** [worlds] holds the folder of each world. */
    fun close(home: Path, worlds: Path) {
        for (folder in FOLDERS) KeptFiles.close(home.resolve(folder))
        try {
            KeptFiles.privateFolder(home.resolve("crash-reports")) // the start scripts have Java write its own crash file there
        } catch (_: IOException) {
        }
        files(home, "command_history.txt*")
        files(home.resolve("downloads"), "log.json")
        for (world in list(worlds, "*")) {
            if (!Files.isDirectory(world, LinkOption.NOFOLLOW_LINKS)) continue
            files(world, "${ServerFiles.PROPERTIES}*")
            for (folder in WORLD_FOLDERS) KeptFiles.close(world.resolve(folder))
        }
    }

    /** What is only linked here is closed when it is used. */
    private fun files(folder: Path, pattern: String) {
        if (KeptFiles.shared(folder)) return
        for (file in list(folder, pattern)) if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) KeptFiles.restrict(file)
    }

    private fun list(folder: Path, pattern: String): List<Path> = try {
        if (Files.isDirectory(folder)) Files.newDirectoryStream(folder, pattern).use { it.toList() } else emptyList()
    } catch (_: IOException) {
        emptyList()
    } catch (_: DirectoryIteratorException) {
        emptyList()
    }
}
