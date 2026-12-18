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

package org.libreblock.gui.rendering.gui.gui.screen.menu.world

import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.difficulty.DifficultyC2SP
import org.libreblock.protocol.packets.c2s.play.difficulty.LockDifficultyC2SP
import kotlin.math.max

/** Layout and rules of the world options screen without an integrated server (spec ui/world-options-remote part A). */
object WorldOptionsSpec {
    const val HEADER = 33
    const val FOOTER = 33
    const val RESERVE = 10
    const val PADDING = 8
    const val COLUMN_SPACING = 8
    const val ROW_SPACING = 4
    const val SECTION_HEIGHT = 17
    const val DIFFICULTY_WIDTH = 130
    const val LOCK_SIZE = 20
    const val GRID_WIDTH = 2 * 150 + COLUMN_SPACING
    const val ROW = 20 + ROW_SPACING
    const val GRID_HEIGHT = SECTION_HEIGHT + 2 * ROW
    const val CONTENT_HEIGHT = GRID_HEIGHT + 2 * PADDING
    const val SCROLL_WIDTH = GRID_WIDTH + 2 * PADDING + 2 * RESERVE
    const val WHEEL_STEP = 10
    const val GAME_MASTER = 2
    const val OPERATOR_TOOLTIP = "options.worldOptions.difficulty.disabled.operator.tooltip"
    const val LOCKED_TOOLTIP = "options.worldOptions.difficulty.disabled.locked.tooltip"
    const val HARDCORE_TOOLTIP = "options.worldOptions.difficulty.disabled.hardcore.tooltip"
    const val GAME_RULES_TOOLTIP = "editGamerule.inGame.disabled.tooltip"

    /** Statement 3: the scroll area height ends at H − 66 after the final clamp. */
    fun scrollHeight(height: Int) = max(0, height - HEADER - FOOTER)
    fun scrollX(width: Int) = width / 2 - SCROLL_WIDTH / 2
    fun maxScroll(height: Int, content: Int = CONTENT_HEIGHT) = max(0, content - scrollHeight(height))
    fun gridX(width: Int) = scrollX(width) + RESERVE + PADDING

    /** Height of a grid with its header and [rows] rows of buttons. */
    fun gridHeight(rows: Int) = SECTION_HEIGHT + rows * ROW

    /** Spec ui/lan-host formulas: the general grid has 4 button rows on a hosted world (3 without the personal button) and 1 otherwise, the multiplayer grid 2. */
    fun generalRows(hosted: Boolean, personal: Boolean) = if (!hosted) 1 else if (personal) 4 else 3

    fun contentHeight(hosted: Boolean, personal: Boolean) = gridHeight(generalRows(hosted, personal)) + 2 * PADDING + if (hosted) PADDING + gridHeight(2) + 2 * PADDING else 0

    /** Top of row [row] (0 the header) of the grid starting [grid] below the general grid's top, at scroll amount [scroll]. */
    fun rowY(row: Int, scroll: Int, grid: Int = 0) = HEADER + PADDING - scroll + grid + if (row == 0) 0 else SECTION_HEIGHT + ROW_SPACING + (row - 1) * ROW

    /** Offset of the multiplayer grid from the general grid: the general grid, its bottom padding, the stack spacing and the next top padding. */
    fun multiplayerGrid(personal: Boolean) = gridHeight(generalRows(true, personal)) + 3 * PADDING

    /** Spec ui/lan-host statement 13: the list background starts at texel (W, H − 33 + trunc(s)) modulo 32. */
    fun textureStart(width: Int, height: Int, scroll: Int) = Pair(Math.floorMod(width, 32), Math.floorMod(height - FOOTER + scroll, 32))

    fun columnX(width: Int, column: Int) = gridX(width) + column * (150 + COLUMN_SPACING)
    fun sectionX(width: Int, sectionWidth: Int) = gridX(width) + (GRID_WIDTH - sectionWidth) / 2

    /** Statement 7: the difficulty group's tooltip key, null when both its buttons are active. */
    fun groupTooltip(gameMaster: Boolean, locked: Boolean, hardcore: Boolean) = when {
        !gameMaster -> OPERATOR_TOOLTIP
        locked -> LOCKED_TOOLTIP
        hardcore -> HARDCORE_TOOLTIP
        else -> null
    }

    fun gameMaster(level: Int) = level >= GAME_MASTER

    /** The wanted and initial values of statements 2, 5, 6, 10 and 12. */
    class State(val initialDifficulty: Difficulties, val initialLock: Boolean) {
        var wantedDifficulty = initialDifficulty
            private set
        var wantedLock = initialLock
            private set

        /** The value the difficulty button shows; a difficulty packet sets it to the level difficulty (statement 12). */
        var shown = initialDifficulty
        var apply = false
            private set

        val asksLock get() = wantedLock != initialLock

        fun next(reverse: Boolean = false) = Difficulties[Math.floorMod(shown.ordinal + if (reverse) -1 else 1, Difficulties.VALUES.size)]

        fun cycle(reverse: Boolean) {
            shown = next(reverse)
            wantedDifficulty = shown
            evaluate()
        }

        fun toggleLock() {
            wantedLock = !wantedLock
            evaluate()
        }

        /** Statement 7: the button shows the wanted difficulty again. */
        fun refresh() {
            shown = wantedDifficulty
        }

        private fun evaluate() {
            apply = wantedDifficulty != initialDifficulty || wantedLock != initialLock
        }

        /** The wanted difficulty when it differs from the initial one. */
        val changedDifficulty get() = wantedDifficulty.takeIf { it != initialDifficulty }

        /** Statement 10 step 3: difficulty before lock, the lock always as true; without [difficulty] when a host takes it (spec ui/lan-host statement 10). */
        fun packets(difficulty: Boolean = true): List<PlayC2SPacket> = listOfNotNull(
            changedDifficulty?.takeIf { difficulty }?.let { DifficultyC2SP(it) },
            if (wantedLock != initialLock) LockDifficultyC2SP(true) else null,
        )

        companion object {
            fun of(difficulty: Difficulties?, locked: Boolean?, hardcore: Boolean) = State(difficulty ?: Difficulties.NORMAL, locked == true || hardcore)
        }
    }
}
