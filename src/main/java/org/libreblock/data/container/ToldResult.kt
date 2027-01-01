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
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.via.OldRecipes
import org.libreblock.protocol.via.ViaTranslation

/**
 * The result of a crafting grid on servers before 1.17, which do not correct what this client shows of it.
 * - Before 1.12 the client works it out on every change of a cell. What the server tells of the result alone stays until the next one.
 * - On 1.12 it shows what the server told last, whatever the grid holds by then, and nothing after a take.
 * - Since 1.13 the told result is there only while the grid holds the same kinds of items as then. The server tells the result of a click right before its answer to it,
 *   so what it tells while clicks are unanswered waits for the next answer and belongs to the grid that click left. Without that answer it counts for no grid, only all contents do.
 */
class ToldResult(private val container: Container, val slot: Int, val inputs: IntRange) {
    private var cells: List<ItemStack?> = emptyList()
    private var stack: ItemStack? = null
    private var waiting: Told? = null
    private val unanswered = ArrayDeque<Click>()

    /** The latest click too many to keep. Until its answer or one to a later click, what is told of the result can be the one of that click. */
    private var lost: Int? = null
    private var filling = false

    /** The grid after the latest click or word of the server. */
    private var settled: List<ItemStack?> = emptyList()

    /** The cells the server empties because the menu was closed, until it tells so. */
    private val leaving = HashSet<Int>()
    private var left = 0

    val active get() = ViaTranslation.older(container.session.connection, ProtocolVersion.v1_17)
    private val works get() = ViaTranslation.older(container.session.connection, ProtocolVersion.v1_12)
    private val waits get() = !ViaTranslation.older(container.session.connection, ProtocolVersion.v1_13)

    /** The click [number] was just applied to the grid and is about to be sent. */
    fun clicked(number: Int) {
        if (!waits) return
        val grid = container.stacks(inputs)
        val click = Click(number, grid.toTypedArray(), BooleanArray(grid.size) { !ContainerClicks.same(settled.getOrNull(it), grid[it]) })
        unanswered += click
        if (unanswered.size > MAX_CLICKS) {
            lost = unanswered.removeFirst().number
            waiting = null
        }
        settled = grid
    }

    fun answered(number: Int) {
        val index = unanswered.indexOfFirst { it.number == number }
        val told = waiting.takeIf { lost == null }
        waiting = null
        if (index >= 0 || number == lost) lost = null
        if (index < 0) return
        val ambiguous = unanswered.take(index).any { it.late } // what was told may be theirs
        val grid = unanswered[index].grid
        repeat(index + 1) { unanswered.removeFirst() } // the ones before it stay unanswered
        if (told != null && grid != null && !ambiguous) accept(told.stack, grid.asList())
    }

    /** The server refused the click [number], and ignores what it gets until it reads that this client knows. */
    fun refused(number: Int) {
        if (lost != null || unanswered.any { it.number == number }) stopWaiting()
    }

    fun tick() {
        if (leaving.isNotEmpty() && ++left >= MAX_WAIT) {
            leaving.clear()
            if (works) work() else show()
        }
        for (click in unanswered) click.age++
    }

    /** No answer is to be expected any more, or it is of no use. */
    fun stopWaiting() {
        unanswered.clear()
        waiting = null
        lost = null
    }

    fun forget() {
        stopWaiting()
        stack = null
        cells = emptyList()
        container.slots[slot].stack = null
    }

    /** The menu was closed. The server empties its grid and tells that of every cell, but not of the result. */
    fun closed() {
        leaving += inputs.filter { container.slots[it].stack != null }
        left = 0
        forget()
    }

    fun tell(result: ItemStack?) {
        if (waits) {
            when {
                unanswered.isNotEmpty() -> waiting = Told(result)
                lost == null && leaving.isEmpty() -> accept(result)
            }
        } else if (leaving.isEmpty()) {
            container.slots[slot].stack = result
        }
    }

    /** The server makes [result] of [grid]. What it told of the grid there is now counts more than what it says of an older one. */
    private fun accept(result: ItemStack?, grid: List<ItemStack?> = container.stacks(inputs)) {
        if (sameGrid && !Container.sameKinds(grid, container.stacks(inputs))) return
        stack = result
        cells = grid
        show()
    }

    /**
     * The server sets the cell [index] itself. Since 1.12 it tells the result first.
     * It did so before it read the unanswered clicks: one that changed this cell as well met another one there, so what it and the ones after it leave is not known.
     */
    fun changeCell(index: Int, value: ItemStack?) {
        val known = sameGrid && waiting == null
        val cell = index - inputs.first
        container.slots[index].stack = value
        leaving -= index
        if (!waits) {
            if (works && !filling) work()
            return
        }
        var met = true
        for (click in unanswered) {
            if (click.changed[cell] && !ContainerClicks.same(click.grid?.get(cell), value)) met = false
            if (met) click.grid?.set(cell, value) else click.grid = null
        }
        settled = container.stacks(inputs)
        if (known) cells = container.stacks(inputs)
        show()
    }

    /** All contents are told at once by [set], with [result]. The cells come behind it, so before 1.12 this client's own one counts. */
    fun contents(result: ItemStack?, set: () -> Unit) {
        val last = unanswered.lastOrNull()?.number ?: lost
        stopWaiting()
        lost = last // the server may not have read it yet
        leaving.clear()
        filling = true
        try {
            set()
        } finally {
            filling = false
        }
        if (works) work() else if (waits) accept(result)
    }

    private val sameGrid get() = Container.sameKinds(cells, container.stacks(inputs))

    /** One craft used the grid. */
    fun used() {
        if (works) work()
    }

    private fun work() {
        cells = container.stacks(inputs)
        container.slots[slot].stack = if (leaving.isEmpty()) OldRecipes.match(container.session, cells)?.result() else null
    }

    /** A click may have changed the grid. More of an item in a cell makes nothing else. */
    fun show() {
        if (works) {
            val grid = container.stacks(inputs)
            val written = grid.size != cells.size || grid.indices.any { !ItemRules.same(grid[it], cells[it]) || (grid[it]?.count ?: 0) < (cells[it]?.count ?: 0) }
            if (written) work() else cells = grid
        } else if (waits) {
            container.slots[slot].stack = if (leaving.isEmpty() && sameGrid && cells.any { it != null }) stack else null
        }
    }

    /** What click [number] left in the grid, null if that is not known, and which cells it [changed]. */
    private class Click(val number: Int, var grid: Array<ItemStack?>?, val changed: BooleanArray) {
        var age = 0

        /** It may never be answered. */
        val late get() = age >= MAX_WAIT
    }

    /** A result told while clicks were unanswered. */
    private class Told(val stack: ItemStack?)

    companion object {
        /** In ticks. */
        const val MAX_WAIT = 100

        /** More unanswered clicks than a player makes, the oldest are given up on. */
        const val MAX_CLICKS = 64
    }
}
