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

package org.libreblock.singleplayer

import com.fasterxml.jackson.annotation.JsonIgnore
import org.libreblock.protocol.versions.VersionLoader
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Instant

data class SingleplayerWorld(
    val id: UUID = UUID.randomUUID(),
    var name: String = "New World",
    var created: Instant = Clock.System.now(),
    var lastPlayed: Instant? = null,
    var seed: String = "",
    var gameMode: String = "Survival",
    var difficulty: String = "Normal",
    var hardcore: Boolean = false,
    var allowCommands: Boolean = false,
    var allowNether: Boolean = true,
    var allowEnd: Boolean = true,
    var viewDistance: Int = 8,
    var simulationDistance: Int = 8,
    var chunkFormat: String = "anvil",
    var pumpkinVersion: String = "",
    var bridgeVersion: String? = null,
    var clientProtocol: Int = VersionLoader.PROTOCOL,
    var iconPath: String? = null,
    var lastExit: ExitRecord? = null,
    var directory: String? = null,
) {
    /** Legacy worlds without a saved directory keep their UUID folder. */
    @get:JsonIgnore
    val directoryName get() = directory ?: id.toString()
}

data class ExitRecord(
    val code: Int? = null,
    val expected: Boolean = false,
    val time: Instant = Clock.System.now(),
    val log: String? = null,
)
