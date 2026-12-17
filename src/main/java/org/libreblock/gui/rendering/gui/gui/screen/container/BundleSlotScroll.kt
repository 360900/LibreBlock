/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.protocol.packets.c2s.play.item.BundleItemSelectedC2SP

/** Scrolling over a bundle slot (spec inventory/containers, tooltip rule 8). */
object BundleSlotScroll {

    /** One scroll event over [slot]; returns whether the slot took it. A changed index is stored, then sent (rule 8.6). */
    fun scroll(container: Container, slot: MenuSlot, tracker: ContainerFormulas.BundleScroll, dx: Double, dy: Double): Boolean {
        val session = container.session
        val stack = slot.stack ?: return false
        if (!ItemRules.inTag(session, ContainerClicks.BUNDLES, stack)) return false
        val shown = ContainerFormulas.bundleShown(ItemRules.bundleContents(session, stack).size)
        val current = container.bundleSelection[slot.index] ?: -1
        val (taken, next) = ContainerFormulas.bundleScroll(tracker, current, shown, dx, dy)
        if (taken && next != current) {
            container.bundleSelection[slot.index] = next
            stack.bundleSelectedIndex = next
            session.connection.send(BundleItemSelectedC2SP(slot.index, next))
        }
        return taken
    }
}
