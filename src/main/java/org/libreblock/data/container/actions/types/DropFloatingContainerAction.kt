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
import org.libreblock.data.container.actions.ContainerAction
import org.libreblock.data.container.transaction.ContainerTransaction
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP

class DropFloatingContainerAction(
    val count: SlotCounts,
) : ContainerAction {


    override fun execute(session: PlaySession, container: Container, transaction: ContainerTransaction) {
        val floating = container.floating ?: return
        val next = when (this.count) {
            SlotCounts.ALL -> null
            SlotCounts.PART -> floating.with(count = floating.count - 1)
        }
        val sync = session.player.items.creative.sync
        if (container is PlayerInventory && sync.attached) {
            if (!sync.drop(if (count == SlotCounts.ALL) floating else floating.with(count = 1))) return
            transaction.floating = next
            transaction.commit()
            return
        }
        transaction.floating = next

        val (id, changes) = transaction.commit()
        session.connection += ContainerClickC2SP(container.id, container.serverRevision, -999, 0, count.ordinal, id, changes, null)
    }
}
