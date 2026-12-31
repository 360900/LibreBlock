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

package org.libreblock.singleplayer.creation

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.config.KeptFiles
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.WorldLock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.zip.ZipFile

/** The server does not start a world whose generation settings a kill or a full disk damaged. */
object GenerationRepair {

    /** Tells the backups of [world]; a [save] copied into its folder since is another world. */
    fun mark(world: SingleplayerWorld, save: Path) = "${world.id} ${Files.readAttributes(save, BasicFileAttributes::class.java).creationTime()}"

    /** Takes missing or damaged settings from the newest backup that is certainly of this world and keeps the damaged file; without one nothing is changed. */
    fun repair(world: SingleplayerWorld, save: Path, backups: Path) {
        val file = save.resolve(WorldGenSettings.FILE)
        if (!damaged(file) || !Files.isDirectory(backups)) return
        try {
            WorldLock.acquireSession(save).use {
                val mark = mark(world, save)
                val zips = Files.newDirectoryStream(backups, "*.zip").use { it.toList() }.sortedByDescending { it.fileName.toString() } // they start with the time
                for (zip in zips) {
                    val settings = ignoreAll { settings(zip, mark, world.directoryName) } ?: continue
                    if (Files.exists(file)) KeptFiles.copy(file, ".corrupt")
                    Files.createDirectories(file.parent)
                    KeptFiles.replace(file, settings, sync = true)
                    Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "$file was missing or damaged and is taken from the backup $zip" }
                    return
                }
            }
        } catch (error: Exception) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not repair $file: $error" }
        }
    }

    /** Missing or cut off; what can be read, but not understood, may be of another version. */
    private fun damaged(file: Path): Boolean {
        if (!Files.exists(file, NOFOLLOW_LINKS)) return true
        return Files.isRegularFile(file, NOFOLLOW_LINKS) && ignoreAll { WorldFiles.read(file, Int.MAX_VALUE) } == null
    }

    private fun settings(zip: Path, mark: String, folder: String): ByteArray? {
        if (ZipFile(zip.toFile()).use { it.comment } != mark) return null
        FileSystems.newFileSystem(zip).use { files ->
            val save = files.getPath(folder)
            return if (WorldGenSettings.read(save) is WorldGenSettings.Result.Valid) Files.readAllBytes(save.resolve(WorldGenSettings.FILE)) else null
        }
    }
}
