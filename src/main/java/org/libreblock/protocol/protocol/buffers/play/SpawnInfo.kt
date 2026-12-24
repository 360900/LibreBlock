/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.entities.data.types.GlobalPositionEntityDataType
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.ResourceLocation

/** `Spawn info`, shared by `Login` and `Respawn`. */
class SpawnInfo(
    val dimension: DimensionProperties,
    val dimensionName: ResourceLocation,
    val gamemode: Gamemodes,
    val previousGamemode: Gamemodes?,
    val flat: Boolean,
    val lastDeathPosition: GlobalPosition?,
    val portalCooldown: Int,
    val seaLevel: Int,
)

fun PlayInByteBuffer.readSpawnInfo(): SpawnInfo {
    val dimensionId = readVarInt()
    val dimension = session.registries.dimension.getOrNull(dimensionId)?.properties ?: throw IllegalArgumentException("Unknown dimension type $dimensionId!")
    val dimensionName = readResourceLocation()
    val gamemode = Gamemodes.VALUES.getOrNull(readVarInt()) ?: Gamemodes.SURVIVAL
    val previousGamemode = readOptionalVarInt()?.let { Gamemodes.VALUES.getOrNull(it) ?: Gamemodes.SURVIVAL }
    val flat = readBoolean()
    val lastDeathPosition = if (readBoolean()) GlobalPositionEntityDataType.read(this) else null
    val portalCooldown = readVarInt()
    val seaLevel = readVarInt()
    return SpawnInfo(dimension, dimensionName, gamemode, previousGamemode, flat, lastDeathPosition, portalCooldown, seaLevel)
}
