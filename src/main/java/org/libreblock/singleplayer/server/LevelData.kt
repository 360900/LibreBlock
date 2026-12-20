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

package org.libreblock.singleplayer.server

import org.libreblock.protocol.protocol.buffers.InByteBuffer
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.GZIPInputStream

/** The level data keys read before each start, with the world list's defaults (spec protocol/server-management 6, ui/world-list 4). */
data class LevelData(
    val name: String = "",
    val gameType: String = GAME_TYPES[0],
    val difficulty: String = NORMAL,
    val hardcore: Boolean = false,
    val locked: Boolean = false,
    val allowCommands: Boolean = false,
) {
    companion object {
        const val FILE = "level.dat"
        const val NORMAL = "normal"
        val GAME_TYPES = listOf("survival", "creative", "adventure", "spectator")
        val DIFFICULTIES = listOf("peaceful", "easy", NORMAL, "hard")

        const val OLD = "level.dat_old"

        fun file(world: Path): Path = world.resolve(FILE)

        /** The previous level data that replacing `level.dat` keeps (ui/world-list). */
        fun old(world: Path): Path = world.resolve(OLD)

        /** Whether [world] holds a save: its `level.dat`, or only `level.dat_old` after a replacement failed midway; such a save is never created anew. */
        fun exists(world: Path): Boolean = Files.exists(file(world)) || Files.exists(old(world))

        /** The level name of the save in [world], or null when its level data cannot be read. */
        fun name(world: Path): String? = try {
            read(file(world)).name
        } catch (_: Exception) {
            null
        }

        fun read(file: Path): LevelData {
            val bytes = try {
                GZIPInputStream(Files.newInputStream(file)).use { it.readAllBytes() }
            } catch (error: IOException) {
                throw IOException("Can not read $file: ${error.message}", error)
            }
            val root = try {
                InByteBuffer(bytes).readNBTTag(false, true)
            } catch (error: Exception) {
                throw IOException("$file is not valid level data: ${error.message}", error)
            }
            return parse(root as? Map<*, *> ?: throw IOException("$file has no root compound"))
        }

        fun parse(root: Map<*, *>): LevelData {
            val data = root["Data"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val type = (data["GameType"] as? Number)?.toInt()?.takeIf { it in GAME_TYPES.indices } ?: 0
            val settings = data["difficulty_settings"] as? Map<*, *>
            val difficulty = settings?.get("difficulty") as? String
            val hardcore = settings?.get("hardcore") as? Number
            val locked = settings?.get("locked") as? Number
            val valid = difficulty in DIFFICULTIES && hardcore != null && locked != null
            return LevelData(
                name = data["LevelName"] as? String ?: "",
                gameType = GAME_TYPES[type],
                difficulty = if (valid) difficulty!! else NORMAL,
                hardcore = valid && hardcore!!.toInt() != 0,
                locked = valid && locked!!.toInt() != 0,
                allowCommands = (data["allowCommands"] as? Number)?.let { it.toInt() != 0 } ?: (type == 1),
            )
        }
    }
}
