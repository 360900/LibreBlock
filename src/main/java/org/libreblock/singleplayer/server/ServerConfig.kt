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

import java.security.SecureRandom

data class ServerConfig(
    val port: Int,
    val managementPort: Int,
    val player: String,
    val managementSecret: String = secret(),
    val seed: String = "",
    val gameMode: String = "Survival",
    val difficulty: String = "Normal",
    val hardcore: Boolean = false,
    val allowCommands: Boolean = false,
    val viewDistance: Int = 8,
    val simulationDistance: Int = 8,
    val motd: String = "LibreBlock local world",
) {
    init {
        require(port in 1..65535) { "Invalid port: $port" }
        require(managementPort in 1..65535 && managementPort != port) { "Invalid management port: $managementPort" }
        require(player.isNotBlank()) { "Player name must not be blank" }
        require(managementSecret.length >= 32 && managementSecret.all { it.isLetterOrDigit() && it.code < 0x80 }) { "Invalid management secret" }
        require(gameMode in GAME_MODES) { "Invalid game mode: $gameMode" }
        require(difficulty in DIFFICULTIES) { "Invalid difficulty: $difficulty" }
        require(viewDistance in 3..32) { "Invalid view distance: $viewDistance" }
        require(simulationDistance in 3..32) { "Invalid simulation distance: $simulationDistance" }
    }

    fun properties(): Map<String, String> = linkedMapOf(
        "server-ip" to HOST,
        "server-port" to port.toString(),
        "online-mode" to "false",
        "enforce-secure-profile" to "false",
        "white-list" to "false",
        "enforce-whitelist" to "false",
        "spawn-protection" to "0",
        "management-server-enabled" to "true",
        "management-server-host" to HOST,
        "management-server-port" to managementPort.toString(),
        "management-server-secret" to managementSecret,
        "management-server-tls-enabled" to "false",
        "level-name" to LEVEL,
        "level-seed" to seed,
        "gamemode" to gameMode.lowercase(),
        "difficulty" to difficulty.lowercase(),
        "hardcore" to hardcore.toString(),
        "view-distance" to viewDistance.toString(),
        "simulation-distance" to simulationDistance.toString(),
        "motd" to motd,
    )

    override fun toString() = "ServerConfig(port=$port, managementPort=$managementPort, player=$player)"

    companion object {
        const val HOST = "127.0.0.1"
        const val LEVEL = "world"
        private const val SECRET_LENGTH = 40
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private val RANDOM = SecureRandom()
        private val GAME_MODES = setOf("Survival", "Creative", "Adventure", "Spectator")
        private val DIFFICULTIES = setOf("Peaceful", "Easy", "Normal", "Hard")

        fun secret(): String = String(CharArray(SECRET_LENGTH) { ALPHABET[RANDOM.nextInt(ALPHABET.length)] })
    }
}
