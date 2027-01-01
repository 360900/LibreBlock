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

import org.libreblock.singleplayer.creation.WorldCreation.Companion.DEBUG
import java.nio.file.Path
import java.security.SecureRandom
import java.util.UUID

/** The keys written into `server.properties` before each start (spec protocol/server-management 6, 69, 70 item 5). */
data class ServerConfig(
    val port: Int,
    val managementPort: Int,
    val player: String,
    val managementSecret: String = secret(),
    val gameMode: String? = LevelData.GAME_TYPES[0],
    val difficulty: String? = LevelData.NORMAL,
    val allowCommands: Boolean = false,
    val creation: Creation? = null,
    val viewDistance: Int = 8,
    val simulationDistance: Int = 8,
    val motd: String = "LibreBlock local world",
    val forceUpgrade: Boolean = false,
    val eraseCache: Boolean = false,
    val safeMode: Boolean = false,
    val host: String = HOST,
    val onlineMode: Boolean = false,
    val playerId: UUID? = null,
    val entityRange: Int = 100,
    val syncWrites: Boolean = false,
    val nativeTransport: Boolean = true,
    /** The save is of a version whose files the server upgrades before it starts. */
    val upgrades: Boolean = false,
    val save: Path? = null,
) {
    /** Creation keys, read by the server only when the folder holds no world (statement 69; spec ui/world-create statements 80 and 81). */
    data class Creation(
        val name: String,
        val seed: String = "",
        val hardcore: Boolean = false,
        val levelType: String = "minecraft:normal",
        val generatorSettings: String = "",
        val generateStructures: Boolean = true,
        val enabledPacks: List<String> = listOf("vanilla"),
        val disabledPacks: List<String> = emptyList(),
        val bonusChest: Boolean = false,
    )

    init {
        require(port in 1..65535) { "Invalid port: $port" }
        require(managementPort in 1..65535 && managementPort != port) { "Invalid management port: $managementPort" }
        require(player.isNotBlank()) { "Player name must not be blank" }
        require(isSecret(managementSecret)) { "Invalid management secret" }
        require(gameMode == null || gameMode in LevelData.GAME_TYPES) { "Invalid game mode: $gameMode" }
        require(difficulty == null || difficulty in LevelData.DIFFICULTIES) { "Invalid difficulty: $difficulty" }
        require(viewDistance in 3..32) { "Invalid view distance: $viewDistance" }
        require(simulationDistance in 3..32) { "Invalid simulation distance: $simulationDistance" }
    }

    fun properties(): Map<String, String> = linkedMapOf(
        "server-ip" to host,
        "server-port" to port.toString(),
        "online-mode" to onlineMode.toString(),
        "max-players" to MAX_PLAYERS.toString(),
        "enforce-secure-profile" to "false",
        "white-list" to "false",
        "spawn-protection" to "0",
        "management-server-enabled" to "true",
        "management-server-host" to HOST,
        "management-server-port" to managementPort.toString(),
        "management-server-secret" to managementSecret,
        "management-server-tls-enabled" to "false",
        "view-distance" to viewDistance.toString(),
        "simulation-distance" to simulationDistance.toString(),
        "motd" to motd,
        "entity-broadcast-range-percentage" to entityRange.coerceIn(10, 1000).toString(),
        "sync-chunk-writes" to syncWrites.toString(),
        "use-native-transport" to nativeTransport.toString(),
        "broadcast-console-to-ops" to "false",
        "force-gamemode" to "false",
    ).apply {
        gameMode?.let { put("gamemode", it) }
        difficulty?.let { put("difficulty", if (creation?.levelType == DEBUG.toString()) "normal" else it) }
        creation?.let {
            put("level-name", it.name)
            put("level-seed", it.seed)
            put("hardcore", it.hardcore.toString())
            put("level-type", it.levelType)
            put("generator-settings", it.generatorSettings)
            put("generate-structures", it.generateStructures.toString())
            put("initial-enabled-packs", it.enabledPacks.joinToString(","))
            put("initial-disabled-packs", it.disabledPacks.joinToString(","))
        }
    }

    /** A copied save is opened in place; new worlds use the server's working directory. */
    fun arguments(): List<String> = buildList {
        val path = save?.toAbsolutePath()
        addAll(listOf("--nogui", "--universe", path?.parent?.toString() ?: UNIVERSE, "--world", path?.fileName?.toString() ?: WORLD))
        if (forceUpgrade) add("--forceUpgrade")
        if (eraseCache) add("--eraseCache")
        if (safeMode) add("--safeMode")
        if (creation?.bonusChest == true) add("--bonusChest")
    }

    override fun toString() = "ServerConfig(host=$host, port=$port, managementPort=$managementPort, player=$player, onlineMode=$onlineMode)"

    companion object {
        const val HOST = "127.0.0.1"
        const val UNIVERSE = "."
        const val WORLD = "world"
        const val SECRET_LENGTH = 40

        /** The 26.4 host admits at most 8 players (spec ui/lan-host statement 57). */
        const val MAX_PLAYERS = 8
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private val RANDOM = SecureRandom()

        /** Spec ui/lan-host statement 59: the host's tracking range is trunc(scaling × base range); the server takes the scaling as a percentage. */
        fun entityRange(scaling: Double) = Math.floor(scaling * 100).toInt().coerceIn(10, 1000)

        fun secret(): String = String(CharArray(SECRET_LENGTH) { ALPHABET[RANDOM.nextInt(ALPHABET.length)] })

        /** The server's check of statement 3 item 1: exactly 40 ASCII letters or digits. */
        fun isSecret(secret: String) = secret.length == SECRET_LENGTH && secret.all { it in ALPHABET }
    }
}
