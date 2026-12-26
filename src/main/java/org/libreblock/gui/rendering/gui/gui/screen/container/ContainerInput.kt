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
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.gui.rendering.gui.mesh.DrawnState

/**
 * The mouse and keyboard model of a container screen (spec inventory/containers, Client click model rules 2 to 6 and 14 to 16).
 * Mouse buttons are numbered as clicks number them: left 0, right 1, middle 2, other buttons by their own number (button 4 is 4).
 */
class ContainerInput(val container: Container, private val send: (slot: Int, button: Int, mode: Int) -> Unit = { slot, button, mode -> ContainerClicks.click(container, slot, button, mode) }) {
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
    private var remainder = 0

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

    /** A mouse press reaching the slot handling. [swap] is the swap button this mouse button is bound to (40 or 0 to 8), if any. */
    fun press(button: Int, slot: MenuSlot?, outside: Boolean, mods: Modifiers, time: Long, pickItem: Boolean = false, swap: Int? = null) {
        val clone = pickItem && infinite
        if (button != 0 && button != 1 && !clone) {
            skipRelease = false
            if (carried != null || swap == null) return
            send(slot?.index ?: return, swap, Container.SWAP)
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
                clone -> send(index, button, Container.CLONE)
                outside -> send(index, button, Container.THROW)
                mods.shift -> send(index, button, Container.QUICK_MOVE)
                else -> send(index, button, Container.PICKUP)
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
        if (dragSlots.add(slot)) updateRemainder()
    }

    /** Every frame: with two or more collected slots, one whose content no longer fits the carried stack leaves the drag. */
    internal fun refreshDrag() {
        if (!dragging || dragSlots.size < 2) return
        val carried = carried ?: return
        if (dragSlots.removeIf { !Container.canQuickReplace(it, carried, true) || !container.canDragTo(it) }) updateRemainder()
    }

    /** What the preview of the drag shows; [refreshDrag] can change it between two mouse moves. */
    internal fun addDrag(state: DrawnState) {
        state.add(dragging)
        if (!dragging) return
        state.add(dragType)
        state.add(remainder)
        for (slot in dragSlots) state.add(slot.index)
    }

    private fun updateRemainder() {
        val carried = carried ?: return
        remainder = if (dragType == CLONE) ItemRules.maxStackSize(carried) else carried.count - dragSlots.sumOf { minOf(preview(it), cap(it, carried)) - (it.stack?.count ?: 0) }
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
        val index = if (outside) Container.OUTSIDE else slot?.index ?: -1
        when {
            pickItem -> send(index, button, Container.CLONE)
            outside -> send(index, button, Container.PICKUP)
            mods.shift -> send(index, button, Container.QUICK_MOVE)
            else -> send(index, button, Container.PICKUP)
        }
    }

    private fun commit() {
        val slots = dragSlots.map { it.index }
        val type = dragType
        endDrag()
        send(Container.OUTSIDE, 4 * type, Container.QUICK_CRAFT)
        for (slot in slots) send(slot, 4 * type + 1, Container.QUICK_CRAFT)
        send(Container.OUTSIDE, 4 * type + 2, Container.QUICK_CRAFT)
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
            send(slot.index, 0, Container.PICKUP_ALL)
            return
        }
        val last = container.lastQuickMoved ?: return
        for (other in container.slots) {
            if (other.owner != slot.owner || other.stack == null || !other.mayPickup() || !Container.canQuickReplace(other, last, true)) continue
            send(other.index, 0, Container.QUICK_MOVE)
        }
    }

    /**
     * A key press handled by the screen (rule 16). [key] identifies the physical key, [selection] whether it is Return, Space or keypad Enter,
     * [swap] the swap button the key is bound to, [drop] and [pickItem] whether it is bound to those keys.
     */
    fun keyPress(key: Any, repeat: Boolean, focused: MenuSlot?, hovered: MenuSlot?, mods: Modifiers, time: Long, selection: Boolean = false, swap: Int? = null, drop: Boolean = false, pickItem: Boolean = false) {
        if (swap != null && carried == null) {
            (hovered ?: focused)?.let { send(it.index, swap, Container.SWAP) }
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
                    mods.alt && infinite -> send(focused.index, button, Container.CLONE)
                    mods.shift -> send(focused.index, button, Container.QUICK_MOVE)
                    else -> send(focused.index, button, Container.PICKUP)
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
            send(target.index, 0, Container.CLONE)
        } else if (drop) {
            send(target.index, if (mods.control) 1 else 0, Container.THROW)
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
            send(focused.index, if (mods.control) 1 else 0, if (mods.shift) Container.QUICK_MOVE else Container.PICKUP)
        }
        endDrag()
    }

    /** The quick-drag preview count of a slot before the stack size cap, or -1 when the slot is not part of the drag. */
    fun preview(slot: MenuSlot): Int {
        if (slot !in dragSlots) return -1
        val carried = carried ?: return -1
        return Container.placeCount(dragType, carried, dragSlots.size) + (slot.stack?.count ?: 0)
    }

    /** The carried count drawn during a drag: with at least two collected slots the remainder as of the last slot that joined or left. */
    fun carriedCount(): Int {
        val carried = carried ?: return 0
        return if (!dragging || dragSlots.size < 2) carried.count else remainder
    }

    /** [command] is the system key, the shortcut modifier on Mac */
    data class Modifiers(val shift: Boolean = false, val control: Boolean = false, val alt: Boolean = false, val command: Boolean = false)

    companion object {
        const val DOUBLE_CLICK = 250L
        const val CHARITABLE = 0
        const val GREEDY = 1
        const val CLONE = 2

        /** The most a drag can put in [slot]: the smaller of the carried maximum stack and the slot maximum. */
        fun cap(slot: MenuSlot, carried: ItemStack) = minOf(ItemRules.maxStackSize(carried), slot.maxStackSize(carried))
    }
}
