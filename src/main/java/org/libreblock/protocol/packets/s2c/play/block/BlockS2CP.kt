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
package org.libreblock.protocol.packets.s2c.play.block

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.breaking.executor.SequencedExecutor
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class BlockS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position: BlockPosition
    val state: BlockState?

    init {
        if (buffer.versionId < ProtocolVersions.V_14W03B) {
            position = buffer.readByteBlockPosition()
            state = buffer.session.registries.blockState.getOrNull(buffer.readVarInt() shl 4 or buffer.readByte().toInt()) // ToDo: When was the meta "compacted"? (between 1.7.10 - 1.8)
        } else {
            position = buffer.readBlockPosition()
            state = buffer.session.registries.blockState.getOrNull(buffer.readVarInt())
        }
    }

    override fun handle(session: PlaySession) {
        session.world[position] = state
        if (state != null) {
            session.camera.interactions.breaking.executor.nullCast<SequencedExecutor>()?.abort(position, state)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Block set (position=$position, state=$state)" }
    }
}
