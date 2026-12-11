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

package org.libreblock.data.container.actions.types

import org.libreblock.data.container.Container
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.actions.ContainerAction
import org.libreblock.data.container.transaction.ContainerTransaction
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP

class DropSlotContainerAction(
    val slot: Int,
    val stack: Boolean,
) : ContainerAction {

    override fun execute(session: PlaySession, container: Container, transaction: ContainerTransaction) {
        val item = transaction[slot] ?: return
        if (container.getSlotType(this.slot)?.canRemove(container, slot, item) != true) {
            return
        }
        val next = if (stack) null else item.with(count = item.count - DECREASE_AMOUNT)

        transaction[slot] = next

        val (id, changes) = transaction.commit()

        if (container is PlayerInventory && session.player.items.creative.sync.attached) {
            val sync = session.player.items.creative.sync
            sync.drop(if (stack) item else item.with(count = DECREASE_AMOUNT))
            if (CreativeInventory.selected == CreativeTabs.INVENTORY) sync.send(slot, next) else sync.broadcast()
        } else {
            session.connection += ContainerClickC2SP(container.id, container.serverRevision, slot, 4, if (stack) 1 else 0, id, changes, null)
        }
    }

    companion object {
        const val DECREASE_AMOUNT = 1
    }
}
