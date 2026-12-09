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
package org.libreblock.protocol.packets.c2s.play.container

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.writeHashedSlot
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.ints.Int2ObjectMap

data class ContainerClickC2SP(
    val containerId: Int,
    val revision: Int,
    val slot: Int,
    val mode: Int,
    val button: Int,
    val actionId: Int,
    val changes: Int2ObjectMap<ItemStack?>,
    val item: ItemStack?,
) : PlayC2SPacket {

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeVarInt(containerId)
        buffer.writeVarInt(revision)

        buffer.writeShort(slot)
        buffer.writeByte(button)
        buffer.writeVarInt(mode)
        buffer.writeVarInt(changes.size)
        for ((slot, value) in changes) {
            buffer.writeShort(slot)
            buffer.writeHashedSlot(value)
        }
        buffer.writeHashedSlot(item)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Container click (containerId=$containerId, revision=$revision, slot=$slot, action=$button, actionId=$actionId, changes=$changes, item=$item)" }
    }
}
