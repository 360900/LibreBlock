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

import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.util.concurrent.ThreadLocalRandom

/** The bundle item override (spec inventory/containers, Bundle item override). */
object BundleClicks {
    val INSERT = minecraft("item.bundle.insert")
    val INSERT_FAIL = minecraft("item.bundle.insert_fail")
    val REMOVE_ONE = minecraft("item.bundle.remove_one")

    fun click(container: Container, slot: MenuSlot, button: Int): Boolean {
        val session = container.session
        val carried = container.floating
        if (carried != null && ItemRules.enabled(session, carried) && ItemRules.bundle(session, carried) && carried(container, slot, carried, button)) return true
        val stack = slot.stack
        if (stack == null || !ItemRules.enabled(session, stack) || !ItemRules.bundle(session, stack)) return false
        return clicked(container, slot, stack, button)
    }

    private fun carried(container: Container, slot: MenuSlot, bundle: ItemStack, button: Int): Boolean {
        val session = container.session
        val contents = ItemRules.bundleContents(session, bundle)
        val stack = slot.stack
        if (button == 0 && stack != null) {
            val space = ItemRules.bundleSpace(session, contents, stack)
            val taken = if (space > 0) slot.tryRemove(stack.count, space) else null
            if (taken != null) {
                container.floating = ItemRules.withBundleContents(session, bundle, ItemRules.inserted(session, contents, taken))
                sound(container, INSERT)
            } else {
                sound(container, INSERT_FAIL)
            }
            return true
        }
        if (button == 1 && stack == null) {
            if (contents.isEmpty()) return true
            val index = selected(container.carriedBundleSelection, contents.size)
            val removed = contents[index]
            val left = slot.safeInsert(removed)
            val rest = contents.filterIndexed { i, _ -> i != index }
            val space = if (left == null) 0 else ItemRules.bundleSpace(session, rest, left)
            container.floating = ItemRules.withBundleContents(session, bundle, if (space == 0) rest else ItemRules.inserted(session, rest, left!!.with(count = space)!!))
            container.carriedBundleSelection = -1
            if (left == null) sound(container, REMOVE_ONE)
            return true
        }
        return false
    }

    private fun clicked(container: Container, slot: MenuSlot, bundle: ItemStack, button: Int): Boolean {
        val session = container.session
        val carried = container.floating
        val contents = ItemRules.bundleContents(session, bundle)
        if (button == 0 && carried != null) {
            if (!slot.allowModification()) {
                sound(container, INSERT_FAIL)
                return true
            }
            val space = ItemRules.bundleSpace(session, contents, carried)
            if (space > 0) {
                slot.stack = ItemRules.withBundleContents(session, bundle, ItemRules.inserted(session, contents, carried.with(count = space)!!))
                container.floating = carried.with(count = carried.count - space)
                sound(container, INSERT)
            } else {
                sound(container, INSERT_FAIL)
            }
            return true
        }
        if (button == 1 && carried == null) {
            if (!slot.allowModification()) return true
            if (contents.isNotEmpty()) {
                val index = selected(container.bundleSelection[slot.index] ?: -1, contents.size)
                container.floating = contents[index]
                slot.stack = ItemRules.withBundleContents(session, bundle, contents.filterIndexed { i, _ -> i != index })
                sound(container, REMOVE_ONE)
            }
            clearSelection(container, slot, bundle)
            return true
        }
        clearSelection(container, slot, bundle)
        return false
    }

    /** Clears the scroll selection of [slot], the menu's and that of both the clicked [bundle] and the slot's current stack, so no bundle model keeps showing a selected item. */
    private fun clearSelection(container: Container, slot: MenuSlot, bundle: ItemStack) {
        container.bundleSelection -= slot.index
        bundle.bundleSelectedIndex = -1
        slot.stack?.bundleSelectedIndex = -1
    }

    private fun selected(selection: Int, size: Int) = if (selection in 0 until size) selection else 0

    /** A sound of the player itself, at its feet. */
    fun sound(container: Container, sound: ResourceLocation) {
        val player = container.session.player
        if (sound == INSERT_FAIL) {
            if (!player.isSilent) player.entitySound(sound, 1.0f, 1.0f)
        } else player.entitySound(sound, 0.8f, 0.8f + ThreadLocalRandom.current().nextFloat() * 0.4f)
    }
}
