/*
 * OpenBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.protocol.packets.s2c.play.map.legacy

import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType

class ScaleLegacyMapS2CP(
    val id: Int,
    buffer: PlayInByteBuffer,
) : LegacyMapS2CP {
    val scale = buffer.readUnsignedByte()

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Scale legacy map (scale=$scale)" }
    }
}
