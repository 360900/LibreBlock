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
import org.libreblock.singleplayer.runtime.RuntimeInstaller
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** What a server's folder held before its files were prepared, so that a preparation that failed (a full disk) leaves nothing of its own behind. */
class PreparedFiles private constructor(private val directory: Path, private val before: Set<Path>?) {

    /** Deletes what is new since [keep]; of the mods only those named in [mods], a player may add others at any time. */
    fun undo(mods: Set<String>) {
        val before = before ?: return // unknown what was there
        val folder = directory.resolve(ServerFiles.MODS)
        for (path in list(directory)?.asReversed() ?: return) {
            if (path in before) continue
            if (path.startsWith(folder) && path != folder && (path.parent != folder || path.fileName.toString() !in mods)) continue
            ignoreAll { Files.deleteIfExists(path) }
        }
    }

    companion object {
        private val PATHS = listOf(ServerFiles.EULA, ServerFiles.PROPERTIES, ServerFiles.OPERATORS, ServerFiles.MODS, RuntimeInstaller.LIBRARIES, FabricServer.VERSIONS, ".fabric")

        fun keep(directory: Path) = PreparedFiles(directory, list(directory)?.toSet())

        /** Folders before their content; links are not followed. Null if a folder can not be read. */
        private fun list(directory: Path): List<Path>? = ignoreAll {
            PATHS.map { directory.resolve(it) }.filter { Files.exists(it, LinkOption.NOFOLLOW_LINKS) }.flatMap { path -> Files.walk(path).use { it.toList() } }
        }
    }
}
