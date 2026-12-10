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

package org.libreblock.singleplayer.pumpkin

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

data class PumpkinConfig(
    val port: Int,
    val seed: String = "",
    val difficulty: String = "Normal",
    val gameMode: String = "Survival",
    val hardcore: Boolean = false,
    val allowCommands: Boolean = false,
    val forceGameMode: Boolean = false,
    val allowNether: Boolean = true,
    val allowEnd: Boolean = true,
    val levelName: String = "world",
    val spawnProtection: Int = 16,
    val viewDistance: Int = 8,
    val simulationDistance: Int = 8,
    val maxPlayers: Int = 1,
    val motd: String = "LibreBlock local world",
    val chunkFormat: String = "anvil",
    val autosaveTicks: Int = 6000,
    val logLevel: String = "info",
) {
    init {
        require(port in 1..65535) { "Invalid port: $port" }
        require(difficulty in DIFFICULTIES) { "Invalid difficulty: $difficulty" }
        require(gameMode in GAME_MODES) { "Invalid game mode: $gameMode" }
        require(levelName.isNotBlank()) { "Level name must not be blank" }
        require(spawnProtection >= 0) { "Invalid spawn protection: $spawnProtection" }
        require(viewDistance in 2..64) { "Invalid view distance: $viewDistance" }
        require(simulationDistance in 2..64) { "Invalid simulation distance: $simulationDistance" }
        require(maxPlayers in 1..100) { "Invalid max players: $maxPlayers" }
        require(chunkFormat in CHUNK_FORMATS) { "Invalid chunk format: $chunkFormat" }
        require(autosaveTicks >= 0) { "Invalid autosave ticks: $autosaveTicks" }
        require(logLevel in LOG_LEVELS) { "Invalid log level: $logLevel" }
    }

    val address get() = "127.0.0.1:$port"

    fun render(): String = buildString {
        appendLine("seed = ${toml(seed)}")
        appendLine("default_difficulty = ${toml(difficulty)}")
        appendLine("default_gamemode = ${toml(gameMode)}")
        appendLine("hardcore = $hardcore")
        appendLine("force_gamemode = $forceGameMode")
        appendLine("allow_nether = $allowNether")
        appendLine("allow_end = $allowEnd")
        appendLine("default_level_name = ${toml(levelName)}")
        appendLine("spawn_protection = $spawnProtection")
        appendLine()
        appendLine("[logging]")
        appendLine("enabled = true")
        appendLine("level = ${toml(logLevel)}")
        appendLine("color = false")
        appendLine("timestamp = true")
        appendLine("file = ${toml(LOG_FILE)}")
        appendLine()
        appendLine("[world]")
        appendLine("autosave_ticks = $autosaveTicks")
        appendLine()
        appendLine("[world.chunk]")
        appendLine("type = ${toml(chunkFormat)}")
        appendLine()
        appendLine("[networking.java]")
        appendLine("enabled = true")
        appendLine("address = ${toml(address)}")
        appendLine("online_mode = false")
        appendLine("encryption = false")
        appendLine("max_players = $maxPlayers")
        appendLine("view_distance = $viewDistance")
        appendLine("simulation_distance = $simulationDistance")
        appendLine("motd = ${toml(motd)}")
        appendLine()
        appendLine("[networking.java.authentication]")
        appendLine("enabled = false")
        appendLine()
        if (allowCommands) {
            appendLine("[commands]")
            appendLine("default_op_level = 2")
            appendLine()
        }
        appendLine("[networking.bedrock]")
        appendLine("enabled = false")
        appendLine()
        appendLine("[networking.query]")
        appendLine("enabled = false")
        appendLine()
        appendLine("[networking.management]")
        appendLine("enabled = false")
        appendLine()
        appendLine("[networking.proxy]")
        appendLine("enabled = false")
        appendLine()
        appendLine("[networking.lan_broadcast]")
        appendLine("enabled = false")
        appendLine()
        appendLine("[plugins]")
        appendLine("enabled = false")
        appendLine()
        appendLine("[update_checker]")
        appendLine("enabled = false")
        appendLine()
        appendLine("[telemetry]")
        appendLine("enabled = false")
    }

    fun write(directory: Path): Path {
        Files.createDirectories(directory)
        val file = directory.resolve(FILE)
        Files.writeString(file, render(), UTF_8)
        return file
    }

    companion object {
        const val FILE = "pumpkin.toml"
        const val LOG_FILE = "latest.log"

        private val DIFFICULTIES = setOf("Peaceful", "Easy", "Normal", "Hard")
        private val GAME_MODES = setOf("Survival", "Creative", "Adventure", "Spectator")
        private val CHUNK_FORMATS = setOf("anvil", "pump")
        private val LOG_LEVELS = setOf("trace", "debug", "info", "warn", "error")

        private fun toml(value: String): String = buildString {
            append('"')
            for (char in value) {
                when (char) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (char < ' ') append("\\u%04x".format(char.code)) else append(char)
                }
            }
            append('"')
        }
    }
}
