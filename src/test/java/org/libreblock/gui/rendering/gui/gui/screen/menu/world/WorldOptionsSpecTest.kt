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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.difficulty.DifficultyC2SP
import org.libreblock.protocol.packets.c2s.play.difficulty.LockDifficultyC2SP
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsSpec as Spec

/** Test vectors of spec ui/world-options-remote part A. */
class WorldOptionsSpecTest {

    private fun sent(state: Spec.State) = state.packets().map { sent(it) }

    private fun sent(packet: PlayC2SPacket) = when (packet) {
        is DifficultyC2SP -> "04 %02X".format(packet.difficulty.ordinal)
        is LockDifficultyC2SP -> "1D " + if (packet.lock) "01" else "00"
        else -> error("$packet")
    }

    @Test
    fun `layout at 427 by 240`() {
        assertEquals(41, Spec.scrollX(427))
        assertEquals(344, Spec.SCROLL_WIDTH)
        assertEquals(174, Spec.scrollHeight(240))
        assertEquals(59, Spec.gridX(427))
        assertEquals(listOf(41, 62, 86), (0..2).map { Spec.rowY(it, 0) })
        assertEquals(217, Spec.columnX(427, 1))
        assertEquals(59 + Spec.DIFFICULTY_WIDTH, 189)
        val tw = 40
        assertEquals(59 + (300 - tw) / 2, Spec.sectionX(427, tw + 8))
        val footer = ScreenSpec.HeaderFooter(427, 240, Spec.HEADER, Spec.FOOTER)
        assertEquals(59, footer.centerX(2 * 150 + 8))
        assertEquals(214, footer.footerButtonY)
        assertEquals(207, 240 - Spec.FOOTER)
        assertEquals(0, Spec.maxScroll(240))
    }

    @Test
    fun `layout at 427 by 140 scrolls by 7`() {
        assertEquals(74, Spec.scrollHeight(140))
        assertEquals(7, Spec.maxScroll(140))
        assertEquals(106, Spec.rowY(2, 0) + 20)
        assertEquals(107, Spec.HEADER + Spec.scrollHeight(140))
        assertEquals(114, ScreenSpec.HeaderFooter(427, 140).footerButtonY)
        assertEquals(listOf(34, 55, 79), (0..2).map { Spec.rowY(it, 7) })
    }

    @Test
    fun `difficulty group rules`() {
        assertNull(Spec.groupTooltip(gameMaster = true, locked = false, hardcore = false))
        assertEquals(Spec.OPERATOR_TOOLTIP, Spec.groupTooltip(gameMaster = false, locked = false, hardcore = false))
        assertEquals(Spec.LOCKED_TOOLTIP, Spec.groupTooltip(gameMaster = true, locked = true, hardcore = true))
        assertEquals(Spec.HARDCORE_TOOLTIP, Spec.groupTooltip(gameMaster = true, locked = false, hardcore = true))
        assertTrue(Spec.State.of(Difficulties.NORMAL, locked = true, hardcore = true).wantedLock)
        assertTrue(Spec.State.of(Difficulties.NORMAL, locked = false, hardcore = true).wantedLock)
        assertTrue(Spec.gameMaster(2))
        assertFalse(Spec.gameMaster(1))
        assertEquals(Difficulties.NORMAL, Spec.State.of(null, null, false).shown)
    }

    @Test
    fun `difficulty presses`() {
        val state = Spec.State.of(Difficulties.NORMAL, false, false)
        assertFalse(state.apply)
        state.cycle(false)
        assertEquals(Difficulties.HARD, state.shown)
        assertTrue(state.apply)
        state.cycle(false)
        assertEquals(Difficulties.PEACEFUL, state.shown)
        state.cycle(false)
        assertEquals(Difficulties.EASY, state.shown)
        assertTrue(state.apply)

        val reverse = Spec.State.of(Difficulties.NORMAL, false, false)
        reverse.cycle(true)
        assertEquals(Difficulties.EASY, reverse.shown)
        reverse.cycle(false)
        assertEquals(Difficulties.NORMAL, reverse.shown)
        assertFalse(reverse.apply)
    }

    @Test
    fun `apply sends difficulty before lock`() {
        val hard = Spec.State.of(Difficulties.NORMAL, false, false)
        hard.cycle(false)
        assertFalse(hard.asksLock)
        assertEquals(listOf("04 03"), sent(hard))

        val lock = Spec.State.of(Difficulties.NORMAL, false, false)
        lock.toggleLock()
        assertTrue(lock.asksLock)
        assertEquals(Difficulties.NORMAL, lock.wantedDifficulty)
        assertEquals(listOf("1D 01"), sent(lock))

        val both = Spec.State.of(Difficulties.NORMAL, false, false)
        both.cycle(false)
        both.toggleLock()
        assertEquals(listOf("04 03", "1D 01"), sent(both))

        val twice = Spec.State.of(Difficulties.NORMAL, false, false)
        twice.toggleLock()
        twice.toggleLock()
        assertFalse(twice.apply)
    }

    /** Spec ui/lan-host statement 10: on a hosted world the host sets the difficulty, only the lock goes out as a packet. */
    @Test
    fun `hosted world leaves the difficulty to the host`() {
        val both = Spec.State.of(Difficulties.NORMAL, false, false)
        assertNull(both.changedDifficulty)
        both.cycle(false)
        both.toggleLock()
        assertEquals(Difficulties.HARD, both.changedDifficulty)
        assertEquals(listOf("1D 01"), both.packets(difficulty = false).map { sent(it) })
        both.cycle(false)
        both.cycle(false)
        both.cycle(false)
        assertNull(both.changedDifficulty)
    }

    @Test
    fun `difficulty packet while open`() {
        val state = Spec.State.of(Difficulties.NORMAL, false, false)
        state.cycle(false)
        state.shown = Difficulties.EASY
        assertTrue(state.apply)
        assertEquals(listOf("04 03"), sent(state))
        state.cycle(false)
        assertEquals(Difficulties.NORMAL, state.shown)
        assertFalse(state.apply)
    }

    @Test
    fun `server unlocks while open, unlocking ends in a lock request`() {
        val state = Spec.State.of(Difficulties.NORMAL, locked = true, hardcore = false)
        assertTrue(state.wantedLock)
        assertEquals(Spec.LOCKED_TOOLTIP, Spec.groupTooltip(true, locked = true, hardcore = false))
        assertNull(Spec.groupTooltip(true, locked = false, hardcore = false))
        state.shown = Difficulties.NORMAL
        assertTrue(state.wantedLock)
        assertFalse(state.apply)
        state.toggleLock()
        assertFalse(state.wantedLock)
        assertTrue(state.apply)
        assertTrue(state.asksLock)
        assertEquals(listOf("1D 01"), sent(state))
    }
}
