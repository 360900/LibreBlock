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

package org.libreblock.protocol.packets.c2s.play.block

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class TestInstanceBlockActionC2SP(
    val position: BlockPosition,
    val action: Int,
    val test: ResourceLocation?,
    val sizeX: Int,
    val sizeY: Int,
    val sizeZ: Int,
    val rotation: Int,
    val ignoreEntities: Boolean,
    val status: Int,
    val errorMessage: ChatComponent?,
) : PlayC2SPacket {

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeBlockPosition(position)
        buffer.writeVarInt(action)
        buffer.writeOptional(test) { buffer.writeResourceLocation(it) }
        buffer.writeVarInt(sizeX)
        buffer.writeVarInt(sizeY)
        buffer.writeVarInt(sizeZ)
        buffer.writeVarInt(rotation)
        buffer.writeBoolean(ignoreEntities)
        buffer.writeVarInt(status)
        buffer.writeOptional(errorMessage) { buffer.writeNBT(it.toNbt()) }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Test instance block action (position=$position, action=$action, test=$test, size=$sizeX/$sizeY/$sizeZ, rotation=$rotation, ignoreEntities=$ignoreEntities, status=$status, errorMessage=$errorMessage)" }
    }
}
