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

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.input.interaction.breaking.executor.LegacyExecutor
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP.Actions
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class LegacyBlockBreakS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position = buffer.readBlockPosition()
    val state: BlockState? = buffer.session.registries.blockState.getOrNull(buffer.readVarInt())
    val action: Actions = Actions[buffer.readVarInt()]
    val successful: Boolean = buffer.readBoolean()

    override fun handle(session: PlaySession) {
        val executor = session.camera.interactions.breaking.executor
        if (executor !is LegacyExecutor) return
        if (action != Actions.FINISHED_DIGGING && action != Actions.START_DIGGING && action != Actions.CANCELLED_DIGGING) return

        if (successful) {
            executor.acknowledge(position)
        } else {
            executor.revert(position)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Block break (position=$position, state=$state, action=$action, successful=$successful)" }
    }
}
