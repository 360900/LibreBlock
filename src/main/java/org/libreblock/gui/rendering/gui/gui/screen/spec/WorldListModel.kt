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

import org.libreblock.singleplayer.WorldSummary

/** Rows, search, selection, scroll and button states of the Select World list (spec ui/world-list statements 18 to 27). */
class WorldListModel(private val keyboard: () -> Boolean = { false }) {
    class Buttons(val play: String, val playActive: Boolean, val edit: Boolean, val delete: Boolean, val recreate: Boolean)

    var shown: List<WorldSummary>? = null
        private set
    var search = ""
        private set
    var entries: List<WorldSummary> = emptyList()
        private set
    var selected: WorldSummary? = null
        private set
    var loadingSelected = false
        private set
    var height = 0
        set(value) {
            field = value
            scroll = scroll
        }
    var scroll = 0.0
        set(value) {
            field = value.coerceIn(0.0, maxScroll.toDouble())
        }

    /** The three file fixing tooltips of Edit, Play and Re-Create; they change only when an entry gets selected. */
    var tooltips = false
        private set

    val loading get() = shown == null
    val rows get() = if (loading) 1 else entries.size
    val maxScroll get() = WorldListSpec.maxScroll(rows, height)
    val selectedIndex get() = selected?.let { entries.indexOf(it) }?.takeIf { it >= 0 }

    /** Statement 20: rebuilds the rows from [set] with the current search, selecting the entry of the previously selected folder again. */
    fun fill(set: List<WorldSummary>) {
        val previous = selected?.folder
        shown = set
        entries = set.filter { it.matches(search) }
        loadingSelected = false
        select(entries.firstOrNull { it.folder == previous })
        scroll = scroll
    }

    /** Statement 22: true when the rows were refilled. */
    fun search(text: String): Boolean {
        if (text == search) return false
        search = text
        fill(shown ?: return false)
        return true
    }

    fun select(entry: WorldSummary?) {
        selected = entry
        loadingSelected = false
        val index = selectedIndex ?: return
        tooltips = entry!!.needsUpgrade
        val top = WorldListSpec.rowTop(index, scroll)
        if (!keyboard() && top + WorldListSpec.ROW_INSET >= 0 && top + WorldListSpec.ROW_HEIGHT - WorldListSpec.ROW_INSET <= height) return
        scroll = ScreenRelayout.scrollIntoView(scroll, 0, height, WorldListSpec.ROW_HEIGHT * index, WorldListSpec.ROW_HEIGHT, maxScroll)
    }

    fun selectRow(index: Int) {
        if (loading) {
            selected = null
            loadingSelected = true
        } else {
            select(entries.getOrNull(index))
        }
    }

    private val selectedRow get() = if (loading) 0.takeIf { loadingSelected } else selectedIndex

    /** Focus arriving without a selection picks the first row, or the last for an upward or backward event. */
    fun enter(last: Boolean) {
        if (selectedRow == null && rows > 0) selectRow(if (last) rows - 1 else 0)
    }

    /** Up (-1) and Down (1) select the neighbouring row; past either end, and for Left or Right (0), the selection drops and the screen continues (false). */
    fun arrow(step: Int): Boolean {
        val next = selectedRow?.plus(step) ?: if (step > 0) 0 else rows - 1
        if (step == 0 || next !in 0 until rows) {
            select(null)
            return false
        }
        selectRow(next)
        return true
    }

    /** The row under the list-relative point, null outside the rows. */
    fun rowAt(x: Int, y: Int, rowLeft: Int): Int? {
        if (x < rowLeft || x >= rowLeft + WorldListSpec.ROW_WIDTH || y < 0 || y >= height) return null
        return (0 until rows).firstOrNull { y >= WorldListSpec.rowTop(it, scroll) && y < WorldListSpec.rowTop(it, scroll) + WorldListSpec.ROW_HEIGHT }
    }

    /** Statement 26: a left click on row [index]; returns the entry to open when it has a primary action and the click is a double click or on the icon. */
    fun click(index: Int, onIcon: Boolean, double: Boolean): WorldSummary? {
        selectRow(index)
        val entry = selected ?: return null
        return entry.takeIf { it.primaryAction && (double || onIcon) }
    }

    /** Statement 27. */
    val buttons: Buttons
        get() {
            val entry = selected ?: return Buttons("selectWorld.select", false, false, false, false)
            val label = when {
                entry.kind == WorldSummary.Kind.BROKEN -> "recover_world.button"
                entry.kind == WorldSummary.Kind.LINK -> "symlink_warning.more_info"
                entry.needsUpgrade -> "selectWorld.upgrade_and_play"
                else -> "selectWorld.select"
            }
            return Buttons(label, entry.primaryAction, entry.editable, true, entry.editable)
        }

    /** The list resize step (spec ui/gaps A5). */
    fun resize() {
        scroll = ScreenRelayout.resize(scroll, 0, height, List(rows) { WorldListSpec.ROW_HEIGHT }, selectedIndex)
    }
}
