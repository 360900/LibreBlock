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

package org.libreblock.gui.rendering.system.window.glfw

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.lwjgl.system.MemoryUtil
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The events are those of GLFW 3.5 with sway and fcitx5. */
class PreeditRepeatsTest {
    private val repeats = PreeditRepeats()

    /** GLFW's memory for the text. */
    private val memory = MemoryUtil.memAllocInt(16)
    private var text = ""

    @AfterEach
    fun free() = MemoryUtil.memFree(memory)

    /** GLFW reports what it has. */
    private fun report(): Boolean {
        val address = MemoryUtil.memAddress(memory)
        if (repeats.repeated(text.length, address)) return false
        val composition = Composition.of(IntArray(text.length) { memory[it] }, IntArray(0), 0, 0)
        assertEquals(text, composition?.text ?: "")
        repeats.handled(text.length, address)
        return repeats.preedit(composition)
    }

    /** The input method sends [text]. */
    private fun preedit(text: String): Boolean {
        this.text = text
        text.forEachIndexed { index, char -> memory.put(index, char.code) }
        return report()
    }

    @Test
    fun `the text repeated after it was accepted is no new composition`() {
        assertTrue(preedit("n"))
        assertFalse(report())
        assertTrue(preedit("ni"))
        repeats.char()
        repeat(3) { assertFalse(report()) }
        assertTrue(preedit("h"))
    }

    @Test
    fun `a new composition equal to the one just accepted is shown`() {
        for (letter in listOf("ㅋ", "あ")) {
            assertTrue(preedit(letter))
            repeat(2) {
                repeats.char()
                assertTrue(preedit(letter))
                assertFalse(report())
            }
        }
    }

    @Test
    fun `the shown text sent again is no news`() {
        assertTrue(preedit("ㅎ"))
        repeat(3) { assertFalse(preedit("ㅎ")) }
        assertTrue(preedit("하"))
        assertTrue(preedit(""))
        assertTrue(preedit("하"))
    }

    @Test
    fun `a key that comes through ends a composition that was deleted`() {
        assertTrue(preedit("n"))
        assertTrue(repeats.key())
        assertFalse(repeats.key())
        assertFalse(report())
        assertTrue(preedit("n"))
    }

    @Test
    fun `a composition ends with the focus, and may go on after it`() {
        assertTrue(preedit("ㅎ"))
        assertTrue(repeats.focusLost())
        assertFalse(repeats.focusLost())
        assertFalse(report())
        assertTrue(preedit("ㅎ"))
    }

    @Test
    fun `keys end nothing without a composition`() {
        assertFalse(repeats.key())
        preedit("n")
        repeats.char()
        assertFalse(repeats.key())
        assertTrue(preedit(""))
        assertFalse(report())
        assertFalse(repeats.key())
    }
}
