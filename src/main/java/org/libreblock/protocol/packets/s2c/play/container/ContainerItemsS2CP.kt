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
package org.libreblock.protocol.packets.s2c.play.container

import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ContainerItemsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val containerId = buffer.readVarInt()
    val revision: Int = buffer.readVarInt()
    val items: Array<ItemStack?> = buffer.readArray { buffer.readItemStack() }
    val floatingItem = buffer.readItemStack()

    /** inventory/player-slots rule 23. */
    override fun handle(session: PlaySession) {
        val container = session.player.items.menu(containerId) ?: return
        container.lock.locked {
            require(items.size <= container.size) { "${items.size} stacks for a menu of ${container.size} slots" }
            for ((slotId, stack) in this@ContainerItemsS2CP.items.withIndex()) {
                container.setItem(slotId, stack)
            }
            container.serverRevision = revision
            session.player.items.carry(container, floatingItem)
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Container items (containerId=$containerId, items=${items.contentToString()}, floating=$floatingItem)" }
    }
}
