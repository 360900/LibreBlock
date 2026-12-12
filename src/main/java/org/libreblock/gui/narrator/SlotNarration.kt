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

package org.libreblock.gui.narrator

import org.libreblock.gui.narrator.NarrationElements.HINT
import org.libreblock.gui.narrator.NarrationElements.TITLE
import org.libreblock.gui.narrator.NarrationElements.USAGE
import org.libreblock.gui.narrator.WidgetNarration.Directions

/** Slot groups, slots and their usage on container screens (spec ui/narration statements 27 to 31, 38 and 39). */
object SlotNarration {
    const val GROUP_USAGE = "narration.group_navigation.usage.slot"
    const val POSITION = "narrator.position.slot"
    const val CREATIVE_COLUMNS = 9
    const val CREATIVE_CELLS = 45

    /** A stack as narration sees it: its item narration (statement 30), hover name and whether it is a bundle. */
    class Stack(val narration: String, val name: String, val bundle: Boolean = false)

    /** Statement 27: a grid of [columns] columns, or a list along [direction]. */
    class Shape(val columns: Int?, val direction: Directions)

    /** Statement 27: the shape of a group from its active members' cell positions. */
    fun shape(positions: List<Pair<Int, Int>>): Shape {
        val columns = positions.map { it.first }.distinct().size
        val rows = positions.map { it.second }.distinct().size
        if (columns > 1 && rows > 1 && columns * rows == positions.size) return Shape(columns, Directions.ANY)
        return Shape(null, if (rows == 1) Directions.HORIZONTAL else if (columns == 1) Directions.VERTICAL else Directions.ANY)
    }

    fun position(output: NarrationOutput, shape: Shape, count: Int, index: Int) = shape.columns?.let { WidgetNarration.gridPosition(output, it, count, index) } ?: WidgetNarration.listPosition(output, POSITION, count, index)

    fun groupUsage(output: NarrationOutput, shape: Shape, count: Int) = WidgetNarration.groupUsage(output, GROUP_USAGE, shape.direction, count)

    /** Statement 30. */
    fun item(output: NarrationOutput, count: Int, name: String) = if (count == 1) name else output.tr("narration.count_and_item", count, name)

    /** Statement 28: contents, slot name and, when there is one, the position. */
    fun title(output: NarrationOutput, contents: String?, name: String, position: String?): String {
        val text = contents ?: output.tr("narration.slot.empty")
        return if (position == null) output.tr("narration.slot.title.named", text, name) else output.tr("narration.slot.title.named.located", text, name, position)
    }

    private fun prefix(focused: Boolean) = if (focused) "narration.slot.usage.focused." else "narration.slot.usage.hovered."

    /** Statement 29: [pickup] is whether the slot lets the player take its item, [place] whether it accepts the carried stack. */
    fun usage(output: NarrationOutput, focused: Boolean, spectator: Boolean, carried: Stack?, slot: Stack?, pickup: Boolean, place: Boolean): String? {
        if (spectator) return null
        val prefix = prefix(focused)
        return when {
            carried != null && carried.bundle && slot != null -> output.tr(prefix + "store", slot.narration, carried.name)
            slot != null && slot.bundle && carried != null -> output.tr(prefix + "store", carried.narration, slot.name)
            carried == null && slot != null && pickup -> output.tr(prefix + "pick_up")
            carried != null && place -> output.tr(prefix + "place", carried.narration)
            else -> null
        }
    }

    /** Statement 31: the tooltip lines after the first as one fragment; a ghost recipe item hints every line. */
    fun hint(lines: List<String>, ghost: Boolean = false): String? {
        val shown = if (ghost) lines else lines.drop(1)
        return shown.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    /** Statement 38: grid position of creative picker [cell] from the start row over max(item count, 45) members. */
    fun creativeTitle(output: NarrationOutput, contents: String?, tab: String, startRow: Int, cell: Int, items: Int): String {
        val text = contents ?: output.tr("narration.slot.empty")
        val position = WidgetNarration.gridPosition(output, CREATIVE_COLUMNS, maxOf(items, CREATIVE_CELLS), startRow * CREATIVE_COLUMNS + cell)
        return if (position == null) output.tr("narration.creative_item", text, tab) else output.tr("narration.creative_item.located", text, tab, position)
    }

    /** Statement 38: picker cell usage; [same] is whether the carried stack is the cell's item with the same components. */
    fun creativeUsage(output: NarrationOutput, focused: Boolean, carried: Stack?, same: Boolean, belowMax: Boolean, otherwise: () -> String?): String? = when {
        carried == null -> otherwise()
        same -> if (belowMax) output.tr(prefix(focused) + "pick_up") else null
        else -> output.tr(prefix(focused) + "destroy", carried.narration)
    }

    /** Statement 38: the destroy slot destroys the carried stack. */
    fun destroyUsage(output: NarrationOutput, focused: Boolean, carried: Stack?) = carried?.let { output.tr(prefix(focused) + "destroy", it.narration) }

    /** Statement 39: crafter grid slot contents and usage, or null to follow statement 29. */
    fun crafterUsage(output: NarrationOutput, focused: Boolean, disabled: Boolean, empty: Boolean, carried: Boolean): String? {
        val state = if (focused) "focused" else "hovered"
        return when {
            disabled -> output.tr("narration.crafter_slot.usage.$state.enable")
            empty && !carried -> output.tr("narration.crafter_slot.usage.$state.disable")
            else -> null
        }
    }

    /** Statement 27: the slot one level deeper, then the group usage while the group has focus. */
    fun group(output: NarrationOutput, title: String, hint: String?, usage: String?, groupUsage: String?, focused: Boolean) {
        val slot = output.nest()
        slot.add(TITLE, title)
        if (hint != null) slot.add(HINT, hint)
        if (usage != null) slot.add(USAGE, usage)
        if (focused && groupUsage != null) output.add(USAGE, groupUsage)
    }
}

/** The recipe book's own widgets (spec ui/narration statement 37). */
object RecipeBookNarration {

    /** The toggle button: "Recipe Book button. Open" or ". Closed" as one fragment, its tooltip as hint and an open or close usage. */
    fun toggle(output: NarrationOutput, shown: Boolean, enabled: Boolean, focused: Boolean, tooltip: String?) {
        output.add(TITLE, WidgetNarration.join(WidgetNarration.buttonTitle(output, output.tr("narrator.button.recipe_book")), output.tr(if (shown) "narration.button.state.open" else "narration.button.state.closed")))
        WidgetNarration.tooltip(output, tooltip)
        if (enabled) output.add(USAGE, output.tr("narration.button.usage.${if (focused) "focused" else "hovered"}.${if (shown) "close" else "open"}"))
    }

    /** A page button with the current page; its tooltip has no narration. */
    fun page(output: NarrationOutput, next: Boolean, page: Int, pages: Int, focused: Boolean) {
        val title = WidgetNarration.join(WidgetNarration.buttonTitle(output, output.tr(if (next) "gui.recipebook.next_page" else "gui.recipebook.previous_page")), output.tr("narration.recipe_book.current_page", page + 1, pages))
        WidgetNarration.button(output, title, true, focused)
    }

    /** A recipe button: with more than one entry its usage is a list part of two fragments. */
    fun recipe(output: NarrationOutput, name: String, entries: Int, enabled: Boolean, focused: Boolean, hint: String?) {
        output.add(TITLE, output.tr("narration.recipe", name))
        WidgetNarration.tooltip(output, hint)
        if (!enabled) return
        val usage = output.tr(if (focused) "narration.button.usage.focused" else "narration.button.usage.hovered")
        if (entries > 1) output.add(USAGE, usage, output.tr(if (focused) "narration.recipe.usage.more.keyboard" else "narration.recipe.usage.more")) else output.add(USAGE, usage)
    }

    /** The overlay's usage while it has focus: the grid usage and the close text, or the close text alone with one button. */
    fun overlayUsage(output: NarrationOutput, buttons: Int) {
        val close = output.tr("narration.recipe.usage.close")
        if (buttons > 1) output.add(USAGE, output.tr("narration.group_navigation.usage.recipe", output.tr(Directions.ANY.key)), close) else output.add(USAGE, close)
    }

    /** The filter button: "Recipe filter: <state>" with the next state alone as switch target; its tooltip has no narration. */
    fun filter(output: NarrationOutput, state: String, next: String, focused: Boolean) = WidgetNarration.cycle(output, CycleNarration(output.tr("gui.recipebook.filter"), state, next, showsName = false), true, focused)

    /** The recipe button hint: its tooltip lines after the first, only while it was highlighted in the last drawn frame. */
    fun hint(highlighted: Boolean, lines: List<String>) = if (highlighted) SlotNarration.hint(lines) else null

    /** Overlay columns: 4 up to 16 entries, else 5. */
    fun overlayColumns(entries: Int) = if (entries <= 16) 4 else 5
}
