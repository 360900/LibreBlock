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

package org.libreblock.protocol.packets.c2s.play.entity.move.vehicle

import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class VehicleInputC2SP(
    val flags: Int,
) : PlayC2SPacket {

    constructor(input: PlayerMovementInput) : this(flagsOf(input))

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeByte(flags)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Player input (flags=$flags)" }
    }

    companion object {
        const val FORWARD = 0x01
        const val BACKWARD = 0x02
        const val LEFT = 0x04
        const val RIGHT = 0x08
        const val JUMP = 0x10
        const val SNEAK = 0x20
        const val SPRINT = 0x40

        fun flagsOf(input: PlayerMovementInput): Int = (if (input.forward) FORWARD else 0) or
            (if (input.backward) BACKWARD else 0) or
            (if (input.left) LEFT else 0) or
            (if (input.right) RIGHT else 0) or
            (if (input.jump) JUMP else 0) or
            (if (input.sneak) SNEAK else 0) or
            (if (input.sprint) SPRINT else 0)
    }
}
