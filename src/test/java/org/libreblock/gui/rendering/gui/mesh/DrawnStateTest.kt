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

package org.libreblock.gui.rendering.gui.mesh

import org.junit.jupiter.api.Test
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DrawnStateTest {
    private val state = DrawnState()

    private fun changed(vararg values: Any?): Boolean {
        state.begin()
        for (value in values) when (value) {
            is Int -> state.add(value)
            is Float -> state.add(value)
            is Boolean -> state.add(value)
            else -> state.add(value)
        }
        return state.changed()
    }

    @Test
    fun `only a difference counts`() {
        val a = Any()
        assertTrue(changed(1, a))
        assertFalse(changed(1, a))
        assertTrue(changed(2, a))
        assertTrue(changed(2, Any()))
        assertTrue(changed(2, null))
        assertFalse(changed(2, null))
    }

    @Test
    fun `fewer or more values are a difference`() {
        changed(1, 2, "a")
        assertTrue(changed(1, 2))
        assertFalse(changed(1, 2))
        assertTrue(changed(1, 2, 0))
        assertTrue(changed(1))
    }

    @Test
    fun `floats are compared by their bits`() {
        val a = Float.fromBits(0x7FC00001)
        assertTrue(changed(a))
        assertFalse(changed(a))
        assertTrue(changed(Float.fromBits(0x7FC00002)))
    }

    @Test
    fun `equal objects draw the same only where told so`() {
        state.begin().same(listOf(1))
        assertTrue(state.changed())
        state.begin().same(listOf(1))
        assertFalse(state.changed())
        state.begin().same(listOf(2))
        assertTrue(state.changed())
    }

    @Test
    fun `a text that changes inside is another drawing`() {
        val inner = BaseComponent(TextComponent("a"))
        val text = BaseComponent(inner, TextComponent("b"))
        fun changed(text: ChatComponent?): Boolean {
            state.begin().text(text)
            return state.changed()
        }
        assertTrue(changed(text))
        assertFalse(changed(text))
        inner += TextComponent("c")
        assertTrue(changed(text))
        assertFalse(changed(text))
        assertTrue(changed(TextComponent("a")))
        assertTrue(changed(null))
        assertFalse(changed(null))
    }

    @Test
    fun `more values than there is room for`() {
        val values = Array<Any?>(100) { it }
        assertTrue(changed(*values))
        assertFalse(changed(*values))
        values[99] = -1
        assertTrue(changed(*values))
    }
}
