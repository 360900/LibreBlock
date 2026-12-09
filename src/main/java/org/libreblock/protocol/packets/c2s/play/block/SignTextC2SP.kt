/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class SignTextC2SP(
    val position: BlockPosition,
    val side: SignSides,
    val lines: Array<ChatComponent>,
) : PlayC2SPacket {

    init {
        check(lines.size == SignBlockEntity.LINES) { "A sign has ${SignBlockEntity.LINES} lines (not ${lines.size})!" }
    }

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeBlockPosition(position)
        for (line in lines) {
            buffer.writeString(line.message)
        }
        buffer.writeVarInt(if (side == SignSides.FRONT) 1 else 0)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Sign text (position=$position)" }
    }
}
