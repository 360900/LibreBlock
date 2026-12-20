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

import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.types.BrewingStandMenu

/** Keyboard Tab order for container screens (spec inventory/containers, Menu layouts, Keyboard Tab order); slot groups are stops only while [slotsShown]. */
class TabOrder(private val slotsShown: () -> Boolean = { true }) {
    private val stops = ArrayList<Stop>()
    var focused: Any? = null
        private set

    /**
     * Adds the stop [id]: [focusable] gives the target that entering it focuses, or null while it is skipped; [member] tells the targets inside it
     * that arrow keys reach, so that Tab leaves the stop from any of them.
     */
    fun add(id: Any, rank: Int, member: (Any?) -> Boolean = { false }, focusable: () -> Any?) {
        stops += Stop(id, rank, stops.size, focusable, member)
    }

    /** Adds one stop per non-empty [SlotSection] of [container] in section order, each focusing its first active slot while the slots are shown. */
    fun addSlots(container: Container) {
        val grouped = container.slots.groupBy { it.section }
        for (section in SlotSection.entries) {
            val list = grouped[section] ?: continue
            val rank = if (container is BrewingStandMenu && section == SlotSection.FUEL) 3 else section.rank
            add(section, rank) { if (slotsShown()) list.firstOrNull { it.active } else null }
        }
    }

    fun clear() {
        stops.clear()
        focused = null
    }

    fun clearFocus() {
        focused = null
    }

    fun focus(target: Any?) {
        focused = target
    }

    /** The available stops with their ranks in insertion order, the narration candidates (ui/narration 36). */
    fun available(): List<Pair<Any, Int>> = stops.filter { it.focusable() != null }.map { it.id to it.rank }

    private fun ordered(): List<Pair<Stop, Any>> = stops
        .sortedWith(compareBy<Stop> { it.rank }.thenBy { it.order })
        .mapNotNull { stop -> stop.focusable()?.let { stop to it } }

    /** Moves focus forward ([backward] = false) or backward ([backward] = true); returns the newly focused target or null. */
    fun step(backward: Boolean = false): Any? {
        val active = ordered()
        if (active.isEmpty()) {
            focused = null
            return null
        }
        val current = active.indexOfFirst { (stop, target) ->
            target == focused || stop.id == focused || stop.member(focused) || (focused is MenuSlot && stop.id == (focused as MenuSlot).section)
        }
        val next = when {
            current < 0 -> if (backward) active.lastIndex else 0
            backward -> if (current == 0) active.lastIndex else current - 1
            else -> if (current == active.lastIndex) 0 else current + 1
        }
        focused = active[next].second
        return focused
    }

    /** Focuses the first available stop (opening with keyboard input, rule 7). */
    fun focusFirst(): Any? {
        val first = ordered().firstOrNull()?.second
        focused = first
        return first
    }

    private data class Stop(val id: Any, val rank: Int, val order: Int, val focusable: () -> Any?, val member: (Any?) -> Boolean)

    companion object {

        /** The button next to [index] in a list of [size] buttons in [columns] columns in the direction of the arrow [key], or null at its edge. */
        fun gridStep(index: Int, size: Int, columns: Int, key: KeyCodes): Int? = when (key) {
            KeyCodes.KEY_LEFT -> (index - 1).takeIf { index % columns > 0 }
            KeyCodes.KEY_RIGHT -> (index + 1).takeIf { index % columns < columns - 1 }
            KeyCodes.KEY_UP -> index - columns
            KeyCodes.KEY_DOWN -> index + columns
            else -> null
        }?.takeIf { it in 0 until size }
    }
}
