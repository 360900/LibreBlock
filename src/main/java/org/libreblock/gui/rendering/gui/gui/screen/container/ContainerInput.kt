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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot

/**
 * The mouse and keyboard model of a container screen (spec inventory/containers, Client click model rules 2 to 6 and 14 to 16).
 * Mouse buttons are numbered as clicks number them: left 0, right 1, middle 2, other buttons by their own number (button 4 is 4).
 */
class ContainerInput(val container: Container) {
    var skipRelease = true
    var swallowRelease = false

    var dragging = false
        private set
    var dragButton = -1
        private set
    var dragType = -1
        private set
    val dragSlots: MutableSet<MenuSlot> = LinkedHashSet()
    private var doubleClick = false

    private var lastSlot: MenuSlot? = null
    private var lastButton = -1
    private var lastTime = Long.MIN_VALUE / 2

    private var lastKeySlot: MenuSlot? = null
    private var lastKey: Any? = null
    private var lastKeyTime = Long.MIN_VALUE / 2
    var doublePress = false
        private set

    private val carried get() = container.floating
    private val infinite get() = container.infiniteMaterials

    /** A mouse press reaching the slot handling (rule 4). [swap] is the swap button this mouse button is bound to (40 or 0 to 8), if any. */
    fun press(button: Int, slot: MenuSlot?, outside: Boolean, mods: Modifiers, time: Long, pickItem: Boolean = false, swap: Int? = null) {
        val clone = pickItem && infinite
        if (button != 0 && button != 1 && !clone) {
            skipRelease = false
            if (carried != null || swap == null) return
            val target = slot ?: return
            ContainerClicks.click(container, target.index, swap, Container.SWAP)
            return
        }
        if (dragging) return
        skipRelease = false
        doubleClick = slot != null && slot === lastSlot && button == lastButton && time - lastTime < DOUBLE_CLICK
        lastSlot = slot
        lastButton = button
        lastTime = time
        if (!outside && slot == null) return
        val index = if (outside) Container.OUTSIDE else slot!!.index
        if (carried == null) {
            when {
                clone -> ContainerClicks.click(container, index, button, Container.CLONE)
                outside -> ContainerClicks.click(container, index, button, Container.THROW)
                mods.shift -> ContainerClicks.click(container, index, button, Container.QUICK_MOVE)
                else -> ContainerClicks.click(container, index, button, Container.PICKUP)
            }
            skipRelease = true
            return
        }
        startDrag(button, when {
            button == 1 -> GREEDY
            clone -> CLONE
            else -> CHARITABLE
        })
    }

    private fun startDrag(button: Int, type: Int) {
        dragging = true
        dragButton = button
        dragType = type
        dragSlots.clear()
        container.resetQuickCraft()
    }

    /** Offers a slot to the active drag (rule 6). */
    fun drag(slot: MenuSlot?, double: Boolean = doubleClick) {
        if (!dragging || slot == null || double) return
        val carried = carried ?: return
        if (dragSlots.size >= carried.count && dragType != CLONE) return
        if (!Container.canQuickReplace(slot, carried, true) || !slot.mayPlace(carried) || !container.canDragTo(slot)) return
        dragSlots += slot
    }

    /** A mouse release (rule 4, release rule). */
    fun release(button: Int, slot: MenuSlot?, outside: Boolean, mods: Modifiers, pickItem: Boolean = false) {
        if (swallowRelease) {
            swallowRelease = false
            return
        }
        if (doubleClick && button == 0 && slot != null && slot === lastSlot && container.canTakeForPickAll(slot)) {
            doubleClick = false
            collect(slot, mods)
            endDrag()
            return
        }
        doubleClick = false
        if (dragging && button != dragButton) {
            endDrag()
            skipRelease = true
            return
        }
        if (skipRelease) {
            skipRelease = false
            return
        }
        if (dragging && dragSlots.isNotEmpty()) {
            commit()
            return
        }
        endDrag()
        if (carried == null) return
        val index = slot?.index ?: -1
        when {
            pickItem -> ContainerClicks.click(container, index, button, Container.CLONE)
            outside -> ContainerClicks.click(container, Container.OUTSIDE, button, Container.PICKUP)
            mods.shift -> ContainerClicks.click(container, index, button, Container.QUICK_MOVE)
            else -> ContainerClicks.click(container, index, button, Container.PICKUP)
        }
    }

    private fun commit() {
        val slots = dragSlots.map { it.index }
        val type = dragType
        endDrag()
        ContainerClicks.drag(container, type, slots)
    }

    fun endDrag() {
        dragging = false
        dragButton = -1
        dragType = -1
        dragSlots.clear()
    }

    /** Double-click collect (rule 14): mode 6, or with Shift the quick move of every matching slot of the same container. */
    private fun collect(slot: MenuSlot, mods: Modifiers) {
        if (!mods.shift) {
            ContainerClicks.click(container, slot.index, 0, Container.PICKUP_ALL)
            return
        }
        val last = container.lastQuickMoved ?: return
        for (other in container.slots) {
            if (other.items !== slot.items || other.stack == null || !other.mayPickup() || !Container.canQuickReplace(other, last, true)) continue
            ContainerClicks.click(container, other.index, 0, Container.QUICK_MOVE)
        }
    }

    /**
     * A key press handled by the screen (rule 16). [key] identifies the physical key, [selection] whether it is Return, Space or keypad Enter,
     * [swap] the swap button the key is bound to, [drop] and [pickItem] whether it is bound to those keys.
     */
    fun keyPress(key: Any, repeat: Boolean, focused: MenuSlot?, hovered: MenuSlot?, mods: Modifiers, time: Long, selection: Boolean = false, swap: Int? = null, drop: Boolean = false, pickItem: Boolean = false) {
        if (swap != null && carried == null) {
            (hovered ?: focused)?.let { ContainerClicks.click(container, it.index, swap, Container.SWAP) }
        }
        if (selection && !repeat) skipRelease = false
        if (!repeat) {
            doublePress = focused === lastKeySlot && time - lastKeyTime < DOUBLE_CLICK && key == lastKey
            lastKeySlot = focused
            lastKeyTime = time
            lastKey = key
        }
        if (focused != null && !dragging && selection && !repeat) {
            val button = if (mods.control) 1 else 0
            if (carried == null) {
                when {
                    mods.alt && infinite -> ContainerClicks.click(container, focused.index, button, Container.CLONE)
                    mods.shift -> ContainerClicks.click(container, focused.index, button, Container.QUICK_MOVE)
                    else -> ContainerClicks.click(container, focused.index, button, Container.PICKUP)
                }
                skipRelease = true
            } else {
                startDrag(button, when {
                    mods.control -> GREEDY
                    mods.alt && infinite -> CLONE
                    else -> CHARITABLE
                })
            }
        }
        if (focused != null) drag(focused, doublePress)
        val target = hovered?.takeIf { it.stack != null } ?: focused ?: return
        if (pickItem && infinite) {
            ContainerClicks.click(container, target.index, 0, Container.CLONE)
        } else if (drop && carried == null) {
            ContainerClicks.click(container, target.index, if (mods.control) 1 else 0, Container.THROW)
        }
    }

    /** The release of a selection key (rule 16). */
    fun keyRelease(focused: MenuSlot?, mods: Modifiers) {
        if (focused != null && doublePress && !mods.control && container.canTakeForPickAll(focused)) {
            doublePress = false
            collect(focused, mods)
            endDrag()
            return
        }
        if (skipRelease) {
            skipRelease = false
            endDrag()
            return
        }
        if (dragging && dragSlots.isNotEmpty()) {
            commit()
            return
        }
        if (focused != null && carried != null) {
            ContainerClicks.click(container, focused.index, if (mods.control) 1 else 0, if (mods.shift) Container.QUICK_MOVE else Container.PICKUP)
        }
        endDrag()
    }

    /** The quick-drag preview count of a slot (rule 6), or -1 when the slot is not part of the drag. */
    fun preview(slot: MenuSlot): Int {
        if (slot !in dragSlots || dragSlots.size < 2) return -1
        val carried = carried ?: return -1
        val existing = slot.stack?.count ?: 0
        val max = minOf(ItemRules.maxStackSize(carried), slot.maxStackSize(carried))
        return minOf(Container.placeCount(dragType, carried, dragSlots.size) + existing, max)
    }

    /** The carried count drawn during a drag: the remainder with at least two collected slots (common rule 7). */
    fun carriedCount(): Int {
        val carried = carried ?: return 0
        if (!dragging || dragSlots.size < 2) return carried.count
        if (dragType == CLONE) return ItemRules.maxStackSize(carried)
        var remaining = carried.count
        for (slot in dragSlots) remaining -= preview(slot) - (slot.stack?.count ?: 0)
        return remaining
    }

    data class Modifiers(val shift: Boolean = false, val control: Boolean = false, val alt: Boolean = false)

    companion object {
        const val DOUBLE_CLICK = 250L
        const val CHARITABLE = 0
        const val GREEDY = 1
        const val CLONE = 2
    }
}
