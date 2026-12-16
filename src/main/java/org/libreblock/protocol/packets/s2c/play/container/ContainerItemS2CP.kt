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

import org.libreblock.data.tutorial.Tutorial
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ContainerItemS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val containerId = buffer.readVarInt()
    val revision: Int = buffer.readVarInt()
    val slot = buffer.readShort().toInt()
    val stack = buffer.readItemStack()

    /** inventory/player-slots rule 22. */
    override fun handle(session: PlaySession) {
        Tutorial.instance.item(stack?.item)
        val items = session.player.items
        val sync = items.creative.sync
        if (sync.attached) require(slot in 0 until PlayerSlots.MENU_SIZE) { "Set slot $slot outside the player inventory menu" }
        items.menu(containerId)?.let { container ->
            container.lock.locked {
                require(slot in 0 until container.size) { "Set slot $slot outside the menu" }
                if (container is PlayerInventory && slot >= PlayerInventory.HOTBAR_OFFSET && stack != null && (container[slot]?.count ?: 0) < stack.count) stack.popTime = PlayerSlots.POP_TIME
                container.setItem(slot, stack)
                container.serverRevision = revision
            }
        }
        if (sync.attached) {
            // Any window's set-slot also updates the inventory menu, without its state id or pop time
            if (containerId != PlayerInventory.CONTAINER_ID) items.inventory.lock.locked { items.inventory.setItem(slot, stack) }
            sync.broadcast()
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Container item (containerId=$containerId, revision=$revision, slot=$slot, stack=$stack)" }
    }
}
