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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Test vectors of spec ui/screens: chat input, history and suggestions. */
class ChatSpecTest {

    @Test
    fun `enter normalizes the text`() {
        assertEquals("hello world", ChatSpec.normalize("  hello \t  world  "))
        assertNull(ChatSpec.normalize("   "))
        assertEquals(256, ChatSpec.normalize("a".repeat(300))!!.length)
        assertEquals("/say hi", ChatSpec.normalize("/say   hi"))
    }

    @Test
    fun `history walks and restores the buffered text`() {
        val history = ChatSpec.History()
        history.add("one")
        history.add("two")
        history.add("two")
        assertEquals(listOf("one", "two"), history.entries)
        assertNull(history.down())
        assertEquals("two", history.up("typed"))
        assertEquals("one", history.up("two"))
        assertNull(history.up("one"))
        assertEquals("two", history.down())
        assertEquals("typed", history.down())
        assertNull(history.down())
    }

    @Test
    fun `history keeps 100 entries`() {
        val history = ChatSpec.History()
        repeat(120) { history.add("m$it") }
        assertEquals(100, history.entries.size)
        assertEquals("m20", history.entries.first())
    }

    @Test
    fun `suggestion list geometry`() {
        val one = ChatSpec.suggestions(427, 240, 10, 48, 1)
        assertEquals(9, one.left)
        assertEquals(213, one.top)
        assertEquals(49, one.width)
        assertEquals(12, ChatSpec.ROW_HEIGHT)
        assertEquals(10, one.textX())
        assertEquals(215, one.textY(0))

        val many = ChatSpec.suggestions(427, 240, 10, 48, 15)
        assertEquals(10, many.rows)
        assertEquals(105, many.top)
        assertEquals(104, many.top - 1)
        assertEquals(225, many.bottom)
        assertEquals(Pair(false, true), ChatSpec.hiddenRows(0, 15))
        assertEquals(listOf(9, 11, 13), ChatSpec.stripDots(9, 49).take(3))

        assertEquals(378, ChatSpec.suggestions(427, 240, 400, 48, 1).left)
    }

    @Test
    fun `suggestion scrolling and usage hints`() {
        assertEquals(0, ChatSpec.scrollTo(0, 9, 15))
        assertEquals(1, ChatSpec.scrollTo(0, 10, 15))
        assertEquals(0, ChatSpec.scrollTo(5, 0, 15))
        assertEquals(213, ChatSpec.usageY(240, 0))
        assertEquals(201, ChatSpec.usageY(240, 1))
        assertEquals(Pair(9, 60), ChatSpec.usageBox(10, 49))
    }
}
