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

package org.libreblock.client.quickplay

import org.libreblock.config.KeptFiles
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.concurrent.Future

/** The quick play log file (spec ui/world-options-remote statement 31). */
object QuickPlayLog {
    enum class Type { SINGLEPLAYER, MULTIPLAYER, REALMS }

    data class WorldData(val type: Type, val id: String, val name: String)

    /** The resolved log file; null without `--quickPlayPath`. */
    @Volatile
    var path: Path? = null

    /** The last world data recorded by a connection or a singleplayer world. */
    @Volatile
    var world: WorldData? = null

    private val IO = ProfilingSources.newSingleThreadExecutor("Quick play log IO") { Thread(it, "Quick play log IO").apply { isDaemon = true } }

    /** A play login: queues a write that reads the world data, the instant and the game mode when it runs. */
    fun login(gamemode: () -> Gamemodes?, path: Path? = this.path, clock: () -> Instant = Instant::now): Future<*>? {
        if (path == null) return null
        if (world == null) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "No world data for the quick play log" }
            return null
        }
        return IO.submit {
            try {
                val data = world ?: return@submit
                val mode = gamemode() ?: return@submit Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "No game mode for the quick play log" }
                Files.deleteIfExists(path)
                path.parent?.let { Files.createDirectories(it) }
                KeptFiles.privateStream(path).use { it.write(json(data, clock(), mode).toByteArray()) } // names worlds and servers
            } catch (error: Throwable) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not write the quick play log: $error" }
            }
        }
    }

    fun json(world: WorldData, instant: Instant, gamemode: Gamemodes): String {
        val fields = listOf(
            "type" to world.type.name.lowercase(),
            "id" to escapeJava(world.id),
            "name" to world.name,
            "lastPlayedTime" to DateTimeFormatter.ISO_INSTANT.format(instant),
            "gamemode" to gamemode.name.lowercase(),
        )
        return fields.joinToString(",", "[{", "}]") { (key, value) -> "${string(key)}:${string(value)}" }
    }

    /** A JSON string with HTML-safe escaping. */
    fun string(text: String) = buildString {
        append('"')
        for (char in text) when (char) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\t' -> append("\\t")
            '\b' -> append("\\b")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\u000C' -> append("\\f")
            '<', '>', '&', '=', '\'', ' ', ' ' -> append("\\u%04x".format(char.code))
            else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
        }
        append('"')
    }

    /** Java string escaping: backslash, double quote and control characters escaped, characters above U+007F as `\u` and four hex digits. */
    fun escapeJava(text: String) = buildString {
        for (char in text) when (char) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\n' -> append("\\n")
            '\t' -> append("\\t")
            '\u000C' -> append("\\f")
            '\r' -> append("\\r")
            else -> if (char < ' ' || char > '\u007F') append("\\u%04X".format(char.code)) else append(char)
        }
    }
}
