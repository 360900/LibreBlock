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

package org.libreblock.protocol.packets.s2c.play.border

import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class InitializeWorldBorderS2CP(buffer: PlayInByteBuffer) : WorldBorderS2CP {
    val center = buffer.readVec2d()
    val oldSize = buffer.readDouble()
    val newSize = buffer.readDouble()
    val duration = buffer.readWideVarLong()
    val absoluteLimit = buffer.readVarInt()
    val warningBlocks = buffer.readVarInt()
    val warningTime = buffer.readVarInt()

    override fun handle(session: PlaySession) {
        session.world.border.initialize(center, oldSize, newSize, duration, absoluteLimit, warningBlocks, warningTime)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Initialize world border (center=$center, oldSize=$oldSize, newSize=$newSize, duration=$duration, absoluteLimit=$absoluteLimit, warningBlocks=$warningBlocks, warningTime=$warningTime)" }
    }
}
