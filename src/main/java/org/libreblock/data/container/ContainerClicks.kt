/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.item.BundleItemSelectedC2SP
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.via.OldRecipes
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Applies a click locally and sends it with the changed slots (spec inventory/containers, Changed slots and the click packet). */
object ContainerClicks {
    const val MAX_CHANGES = 128
    val BUNDLES = minecraft("bundles")

    /** No packet changes the menu or the inventory in between: both locks are taken in the order of the packets. */
    fun click(container: Container, slot: Int, button: Int, mode: Int): Unit = container.lock.locked { container.inventory.lock.locked { predict(container, slot, button, mode) } }

    private fun predict(container: Container, slot: Int, button: Int, mode: Int) {
        require(button in Byte.MIN_VALUE..Byte.MAX_VALUE) { "Click button $button out of range" }
        require(slot in Short.MIN_VALUE..Short.MAX_VALUE) { "Click slot $slot out of range" }
        // the off hand key over a slot is newer than 1.15, older servers ignore it without a correction
        if (mode == Container.SWAP && button == Container.OFFHAND_BUTTON && ViaTranslation.older(container.session.connection, ProtocolVersion.v1_16)) return
        if (container.hitsUntoldResult(slot, mode)) return
        if (mode == Container.QUICK_MOVE || mode == Container.SWAP) deselectBundle(container, slot)
        container.beforeClick(slot, button, mode)
        val snapshot = container.snapshot()
        val before = container.slots.map { it.stack }
        container.click(slot, button, mode)
        val changes = Int2ObjectLinkedOpenHashMap<ItemStack?>()
        for ((index, menuSlot) in container.slots.withIndex()) {
            val stack = menuSlot.stack
            if (same(before[index], stack)) continue
            changes[index] = stack
        }
        check(changes.size <= MAX_CHANGES) { "Too many changed slots: ${changes.size}" }
        val item = if (ViaTranslation.namesClickedItem(container.session.connection)) clickedItem(container, slot, mode, before) else container.floating
        val error = (changes.values + item).firstNotNullOfOrNull { hashError(container, it) }
        if (error != null) {
            container.restore(snapshot)
            Log.log(LogMessageType.NETWORK_OUT, LogLevels.WARN) { "Container click not sent: $error" }
            return
        }
        val named = if (item != null && item.count < 1) OldRecipes.known(container.session, item) else item
        container.session.connection.send(ContainerClickC2SP(container.id, container.numberClick(), slot, mode, button, 0, changes, named))
    }

    /** What an old server compares a click with: after another item it ignores further clicks until this client has acknowledged its refusal. */
    private fun clickedItem(container: Container, slot: Int, mode: Int, before: List<ItemStack?>) = when (mode) {
        Container.PICKUP -> before.getOrNull(slot)
        Container.QUICK_MOVE -> if (ViaTranslation.namesMovedItem(container.session.connection)) container.quickMoved else container.quickRepeated
        else -> null
    }

    /**
     * Why [stack] can not travel as a hashed slot, null when it can: an added component that fails to hash, such as a negative `minecraft:repair_cost` from the wire or from an anvil result predicted with one.
     * No click packet is sent and the click is undone locally (protocol/item-components, Hashed slot; other/gaps-10 statement 12).
     */
    fun hashError(container: Container, stack: ItemStack?): String? {
        if (stack == null) return null
        if (stack.components.added.size > 256) return "too many added components"
        if (stack.components.removed.size > 256) return "too many removed components"
        val registries = container.session.registries
        for ((type, value) in stack.components.added) {
            try {
                ComponentDataForm.of(type, value, registries) ?: return "component $type has no data form"
            } catch (error: Exception) {
                return "component $type does not hash: ${error.message}"
            }
        }
        return null
    }

    /** Sends the drag of click rule 5: start marker, one continue marker per slot, end marker. */
    fun drag(container: Container, type: Int, slots: Collection<Int>) {
        click(container, Container.OUTSIDE, 4 * type, Container.QUICK_CRAFT)
        for (slot in slots) click(container, slot, 4 * type + 1, Container.QUICK_CRAFT)
        click(container, Container.OUTSIDE, 4 * type + 2, Container.QUICK_CRAFT)
    }

    /** Presses menu button [id] (enchanting option, loom pattern, stonecutter recipe): the local handler, then the inventory-button packet only when it passes. */
    fun button(container: Container, id: Int): Boolean {
        if (!container.clickButton(id)) return false
        container.session.connection.send(ContainerButtonC2SP(container.id, id))
        return true
    }

    /** Clears the bundle selection of a slot holding a minecraft:bundles item and sends the -1 selection (tooltip rule 8.7). */
    fun deselectBundle(container: Container, slot: Int) {
        val stack = container.slots.getOrNull(slot)?.stack ?: return
        if (!ItemRules.inTag(container.session, BUNDLES, stack)) return
        container.bundleSelection -= slot
        stack.bundleSelectedIndex = -1
        container.session.connection.send(BundleItemSelectedC2SP(slot, -1))
    }

    fun same(a: ItemStack?, b: ItemStack?) = if (a == null || b == null) a == b else a.count == b.count && ItemRules.same(a, b)
}
