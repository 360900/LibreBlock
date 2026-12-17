/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackSelectionModel
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenSpec.Controls
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import kotlin.math.max

/** One list of the pack screen: a title row, then a row per shown pack (spec ui/pack-selection statements 8 to 10). Positions are GUI pixels. */
class PackList {
    class Row(val pack: Pack?)

    var rows: List<Row> = listOf(Row(null))
        private set
    var selected: Row? = null

    /** The row holding the list's focus; after a refresh it can be a row that left the list. */
    var focused: Row? = null
    var scroll = 0.0
        private set
    var left = 0
    var height = 0
    var dragging = false

    val packs get() = rows.size - 1
    val bottom get() = PackScreenSpec.LIST_TOP + height
    val maxScroll get() = max(0, PackScreenSpec.content(packs) - height)
    val canScroll get() = maxScroll > 0
    val rowLeft get() = left + PackScreenSpec.ROW_INSET
    val rowWidth get() = if (canScroll) PackScreenSpec.ROW_WIDTH_SCROLLING else PackScreenSpec.ROW_WIDTH
    val textWidth get() = if (canScroll) PackScreenSpec.TEXT_WIDTH_SCROLLING else PackScreenSpec.TEXT_WIDTH
    val iconLeft get() = rowLeft + PackScreenSpec.ROW_INSET
    val barLeft get() = left + PackScreenSpec.BAR_LEFT

    fun top(index: Int) = (if (index == 0) PackScreenSpec.LIST_TOP + PackScreenSpec.ROW_INSET else PackScreenSpec.LIST_TOP + PackScreenSpec.ROW_INSET + PackScreenSpec.TITLE_ROW + PackScreenSpec.PACK_ROW * (index - 1)) - scroll.toInt()

    fun top(row: Row) = top(rows.indexOf(row))

    fun rowHeight(index: Int) = if (index == 0) PackScreenSpec.TITLE_ROW else PackScreenSpec.PACK_ROW

    /** Setting the scroll clamps it to the content the list holds at that moment. */
    fun scrollTo(value: Double) {
        scroll = value.coerceIn(0.0, maxScroll.toDouble())
    }

    fun clamp() = scrollTo(scroll)

    fun clear() {
        rows = listOf(Row(null))
        selected = null
    }

    fun add(pack: Pack) = Row(pack).also { rows = rows + it }

    /** Selects a row and scrolls it into view when the input type is keyboard or its content box is cut off (ui/widgets statement 75). */
    fun select(row: Row, keyboard: Boolean) {
        selected = row
        val index = rows.indexOf(row)
        if (index < 0) return
        val height = rowHeight(index)
        val inset = PackScreenSpec.ROW_INSET
        if (!keyboard && top(index) + inset >= PackScreenSpec.LIST_TOP && top(index) + height - inset <= bottom) return
        reveal(row)
    }

    /** Scrolls a row inside the 2-pixel margins. */
    fun reveal(row: Row) {
        val index = rows.indexOf(row)
        if (index < 0) return
        val inset = PackScreenSpec.ROW_INSET
        if (top(index) < PackScreenSpec.LIST_TOP + inset) scrollTo(scroll + top(index) - PackScreenSpec.LIST_TOP - inset)
        if (top(index) + rowHeight(index) > bottom - inset) scrollTo(scroll + top(index) + rowHeight(index) - bottom + inset)
    }

    fun contains(x: Int, y: Int) = x >= left && x < left + PackScreenSpec.LIST_WIDTH && y >= PackScreenSpec.LIST_TOP && y < bottom

    fun rowAt(x: Int, y: Int): Row? {
        if (!contains(x, y) || x < rowLeft || x >= rowLeft + rowWidth) return null
        return rows.indices.firstOrNull { y >= top(it) && y < top(it) + rowHeight(it) }?.let { rows[it] }
    }

    val bar get() = ScrollArea(left, PackScreenSpec.LIST_TOP, PackScreenSpec.LIST_WIDTH, height, PackScreenSpec.content(packs), PackScreenSpec.WHEEL_STEP.toDouble(), barLeft).also { it.amount = scroll }

    fun overBar(x: Double, y: Double) = canScroll && bar.isOverBar(x, y)

    fun wheel(amount: Double) = scrollTo(scroll - amount * PackScreenSpec.WHEEL_STEP)

    fun drag(y: Double, dy: Double) {
        if (!dragging) return
        scrollTo(when {
            y < PackScreenSpec.LIST_TOP -> 0.0
            y > bottom -> maxScroll.toDouble()
            else -> scroll + dy * max(1, maxScroll) / max(1, height - bar.handleHeight)
        })
    }
}

/** Rows, focus, selection and scrolling of both lists of the pack screen (spec ui/pack-selection statements 13 to 26). */
class PackScreenModel(val columns: PackSelectionModel, private val texts: (Pack) -> Pair<String, String> = { Pair(it.title.toString(), it.description.toString()) }) {
    enum class Keys { ENTER, UP, DOWN, LEFT, RIGHT }

    val available = PackList()
    val selected = PackList()

    /** The list that is the screen's focused widget. */
    var focus: PackList? = null
        private set
    var search = ""
        set(value) {
            if (field == value) return
            field = value
            rebuild()
        }
    var keyboard: () -> Boolean = { false }
    var onFocus: (PackList) -> Unit = {}
    var onIncompatible: (Pack) -> Unit = { select(it) }
    var onToggle: (Pack, Boolean) -> Unit = { _, _ -> }

    init {
        rebuild()
    }

    fun column(list: PackList): List<Pack> = if (list === selected) columns.selected else columns.available

    private fun shown(pack: Pack) = texts(pack).let { PackSelectionModel.matches(search, pack.id, it.first, it.second) }

    /** The list takes the screen's focus; the list that had it forgets its focused row. */
    fun focus(list: PackList) {
        gained(list)
        onFocus(list)
    }

    fun gained(list: PackList) {
        if (focus === list) return
        focus?.focused = null
        focus = list
    }

    fun lost(list: PackList) {
        if (focus !== list) return
        list.focused = null
        focus = null
    }

    private fun focusRow(list: PackList, row: PackList.Row) {
        focus(list)
        list.focused = row
        list.select(row, keyboard())
    }

    /** Empties and refills both lists, the Selected list first; the [target] row takes focus the moment it is added, so its scroll is tested against the partial content (statement 23). */
    private fun pass(filter: Boolean, target: Pack?, into: PackList?) {
        for (list in arrayOf(selected, available)) {
            list.clear()
            for (pack in column(list)) {
                if (filter && !shown(pack)) continue
                val row = list.add(pack)
                if (list === into && pack === target) focusRow(list, row)
            }
        }
        selected.clamp()
        available.clamp()
    }

    /** A search change or a refresh: one pass, no selected row. */
    fun rebuild() = pass(true, null, null)

    private fun rebuild(target: Pack, into: PackList) {
        pass(false, target, into)
        pass(true, target, into)
    }

    fun refresh() {
        columns.refresh()
        rebuild()
    }

    fun select(pack: Pack) {
        columns.select(pack)
        onToggle(pack, true)
        rebuild(pack, selected)
    }

    fun unselect(pack: Pack) {
        if (!columns.canUnselect(pack)) return
        columns.unselect(pack)
        onToggle(pack, false)
        rebuild(pack, available)
    }

    fun move(list: PackList, pack: Pack, up: Boolean) {
        if (if (up) !columns.canMoveUp(pack) else !columns.canMoveDown(pack)) return
        columns.move(pack, up)
        rebuild(pack, list)
    }

    fun controls(list: PackList, pack: Pack) = PackScreenSpec.controls(list === selected, pack.required, columns.canMoveUp(pack), columns.canMoveDown(pack))

    fun hovered(list: PackList, x: Int, y: Int) = list.rowAt(x, y)

    /** Statement 15. */
    fun showsControls(list: PackList, row: PackList.Row, hovered: PackList.Row?): Boolean {
        val pack = row.pack ?: return false
        return columns.interactive(pack) && (row === hovered || (row === list.selected && focus === list && list.focused != null))
    }

    /** The outline colour of a row (ui/widgets statement 74). */
    fun outline(list: PackList, row: PackList.Row, hovered: PackList.Row?, mouse: Boolean): Int? = when {
        row === list.selected -> if (focus === list && list.focused != null) WHITE else GREY
        row === hovered && mouse -> GREY
        else -> null
    }

    /** A left press at the truncated pointer (statements 19 and 20); false when it hits neither a row nor the scroll bar. */
    fun press(list: PackList, x: Int, y: Int): Boolean {
        if (list.overBar(x.toDouble(), y.toDouble())) {
            list.dragging = true
            focus(list)
            return true
        }
        val row = list.rowAt(x, y) ?: return false
        val pack = row.pack
        val control = if (pack == null || !columns.interactive(pack)) null else controls(list, pack).firstOrNull { it.inZone(x - list.iconLeft, y - list.top(row) - PackScreenSpec.ROW_INSET) }
        if (pack == null || control == null) {
            focusRow(list, row)
        } else when (control) {
            Controls.SELECT -> if (pack.compatibility.compatible) select(pack) else {
                focusRow(list, row)
                onIncompatible(pack)
            }

            Controls.UNSELECT -> unselect(pack)
            Controls.MOVE_UP -> move(list, pack, true)
            Controls.MOVE_DOWN -> move(list, pack, false)
        }
        focus(list)
        return true
    }

    /** A key press while [list] is the screen's focused widget (statement 25); it goes to the selected row, else to the focused one. */
    fun key(list: PackList, key: Keys, shift: Boolean): Boolean {
        val pack = (list.selected ?: list.focused)?.pack ?: return false
        when (key) {
            Keys.ENTER -> if (list !== available) unselect(pack) else if (pack.compatibility.compatible) select(pack) else onIncompatible(pack)
            Keys.UP -> if (shift) move(list, pack, true) else return false
            Keys.DOWN -> if (shift) move(list, pack, false) else return false
            else -> return false
        }
        return true
    }

    /** Arrow navigation inside the focused list (ui/widgets statement 76); false when the list drops its focus and selection and the screen continues. */
    fun arrow(list: PackList, key: Keys): Boolean {
        val current = list.focused?.let { list.rows.indexOf(it) }?.takeIf { it >= 0 && focus === list }
        if (current == null) {
            enter(list, key == Keys.UP)
            return true
        }
        val next = when (key) {
            Keys.UP -> current - 1
            Keys.DOWN -> current + 1
            else -> -1
        }
        if (next !in list.rows.indices) {
            list.focused = null
            list.selected = null
            return false
        }
        focusRow(list, list.rows[next])
        return true
    }

    /** Focus arrives from outside: the kept selected row, else the title row, or the last row for an upward or backward event. */
    fun enter(list: PackList, last: Boolean) = focusRow(list, list.selected ?: if (last) list.rows.last() else list.rows.first())

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val GREY = 0xFF808080.toInt()
    }
}
