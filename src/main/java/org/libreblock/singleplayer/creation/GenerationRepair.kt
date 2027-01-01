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
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.time.LocalDateTime
import java.util.zip.ZipFile

/** The server does not start a world whose generation settings a kill or a full disk damaged. */
object GenerationRepair {

    /** Tells the backups of [world]; a [save] copied into its folder since is another world. */
    fun mark(world: SingleplayerWorld, save: Path) = "${world.id} ${Files.readAttributes(save, BasicFileAttributes::class.java).creationTime()}"

    /** An old save gets its settings from the upgrade, and new worlds do not have settings on disk yet. */
    fun needsConsent(save: Path) =
        WorldFiles.initialized(save) && !WorldFiles.needsUpgrade(save) && WorldGenSettings.read(save) == WorldGenSettings.Result.Unreadable

    /** Restores a known good copy. With confirmation, back up the save first and write fresh settings if needed. */
    fun repair(
        world: SingleplayerWorld, save: Path, backups: Path, confirmed: Boolean = false,
        checkStop: () -> Unit = {}, exclude: Set<Path> = emptySet(), backingUp: () -> Unit = {},
    ) {
        val file = save.resolve(WorldGenSettings.FILE)
        if (!confirmed && (!damaged(file) || !Files.isDirectory(backups))) return
        try {
            WorldLock.acquireSession(save).use {
                if (confirmed && !needsConsent(save)) return
                val mark = mark(world, save)
                if (confirmed) {
                    backingUp()
                    WorldFiles.backup(save, world.directoryName, backups, LocalDateTime.now(), mark, complete = true, checkStop = checkStop, exclude = exclude)
                }
                kept(mark, world.directoryName, backups, checkStop)?.let { (zip, settings) ->
                    checkStop()
                    keepDamaged(file)
                    CreationFiles.replaceTerrainSettings(save, settings)
                    Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "$file was missing or damaged and is taken from the backup $zip" }
                    return
                }
                if (confirmed) {
                    val level = listOf(WorldFiles.LEVEL, WorldFiles.LEVEL_OLD).firstNotNullOfOrNull { name ->
                        ignoreAll { WorldFiles.read(save.resolve(name), summary = true)["Data"] as? Map<*, *> }
                    } ?: throw IOException("Could not read the saved level for terrain recovery")
                    val dimensions = CreationPacks(save.resolve(WorldRecreation.DATA_PACKS)).defaultDimensions(WorldFiles.enabledPacks(level))
                    if (WorldGenSettings.OVERWORLD !in dimensions) throw IOException("The data packs have no overworld settings")
                    checkStop()
                    keepDamaged(file)
                    CreationFiles.newTerrainSettings(save, WorldSeed.parse(world.seed), dimensions)
                }
            }
        } catch (error: Exception) {
            if (confirmed) throw error
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not repair $file: $error" }
        }
    }

    /** Whether [repair] finds a known good copy. */
    fun restorable(world: SingleplayerWorld, save: Path, backups: Path) =
        Files.isDirectory(backups) && ignoreAll { kept(mark(world, save), world.directoryName, backups) } != null

    private fun kept(mark: String, folder: String, backups: Path, checkStop: () -> Unit = {}): Pair<Path, ByteArray>? {
        val zips = Files.newDirectoryStream(backups, "*.zip").use { it.toList() }.sortedByDescending { it.fileName.toString() } // they start with the time
        return zips.firstNotNullOfOrNull { zip ->
            checkStop()
            ignoreAll { settings(zip, mark, folder) }?.let { zip to it }
        }
    }

    private fun keepDamaged(file: Path) {
        if (Files.notExists(file, NOFOLLOW_LINKS)) return
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) throw IOException("$file is not a regular file")
        KeptFiles.copy(file, ".corrupt")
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
