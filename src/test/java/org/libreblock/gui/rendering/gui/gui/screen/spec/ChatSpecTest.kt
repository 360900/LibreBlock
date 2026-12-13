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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun `suggestions appear on their own only with the option`() {
        val list = ChatSpec.Suggestions<String>()
        list.set(listOf("a", "b"), true)
        assertTrue(list.shown)
        assertEquals("a", list.active)
        list.set(listOf("a", "b"), false)
        assertFalse(list.shown)
        assertNull(list.active)
        list.set(emptyList(), true)
        assertFalse(list.shown)
        list.update(listOf("late"))
        assertTrue(list.shown)
    }

    @Test
    fun `tab shows a hidden list and escape hides it`() {
        val list = ChatSpec.Suggestions<String>()
        list.set(listOf("a", "b", "c"), false)
        assertNull(list.tab(false))
        assertTrue(list.shown)
        assertTrue(list.hide())
        assertFalse(list.shown)
        assertFalse(list.hide())
        list.update(listOf("late"))
        assertFalse(list.shown)
        assertNull(list.tab(false))
        assertTrue(list.shown)
    }

    @Test
    fun `tab inserts the selected row and the next one right after an insertion`() {
        val list = ChatSpec.Suggestions<String>()
        list.set(listOf("a", "b", "c"), true)
        assertEquals("a", list.tab(false))
        assertEquals("b", list.tab(false))
        assertEquals("a", list.tab(true))
        assertEquals("c", list.tab(true))
        list.move(1)
        assertEquals(0, list.selected)
        assertEquals("a", list.tab(false))
        list.move(-1)
        assertEquals("c", list.tab(false))
    }

    @Test
    fun `selection wraps and keeps the selected row visible`() {
        val list = ChatSpec.Suggestions<Int>()
        list.set(List(15) { it }, true)
        assertEquals(10, list.rows)
        list.move(-1)
        assertEquals(14, list.selected)
        assertEquals(5, list.offset)
        list.move(1)
        assertEquals(0, list.selected)
        assertEquals(0, list.offset)
        repeat(10) { list.move(1) }
        assertEquals(1, list.offset)
    }

    @Test
    fun `pointer and wheel on the list`() {
        val list = ChatSpec.Suggestions<Int>()
        list.set(List(15) { it }, true)
        list.wheel(-1.0)
        assertEquals(1, list.offset)
        list.wheel(-10.0)
        assertEquals(5, list.offset)
        list.hover(2)
        assertEquals(7, list.selected)
        assertEquals(9, list.click(4))
        assertEquals(10, list.tab(false))
        list.wheel(3.0)
        assertEquals(2, list.offset)
        list.wheel(9.0)
        assertEquals(0, list.offset)
        assertNull(list.click(10))
        list.hide()
        assertNull(list.click(0))
    }

    @Test
    fun `preview of the selected suggestion`() {
        assertEquals("memode", ChatSpec.preview("gamemode", "ga"))
        assertNull(ChatSpec.preview("gamemode", "gamemode"))
        assertNull(ChatSpec.preview("minecraft:stone", "sto"))
        assertEquals("give", ChatSpec.preview("give", ""))
    }

    @Test
    fun `a list opened with tab speaks its first row, one that opens by itself does not`() {
        val list = ChatSpec.Suggestions<String>()
        val spoken = ArrayList<Int>()
        list.onChoose = { spoken += it }
        list.set(listOf("give", "gamemode", "gamerule", "getblock", "gc"), false)
        assertNull(list.tab(false))
        assertEquals(listOf(0), spoken)
        list.move(1)
        list.move(-1)
        list.hover(0)
        assertEquals(listOf(0, 1, 0), spoken)
        list.hide()
        list.tab(false)
        assertEquals(listOf(0, 1, 0, 0), spoken)
        list.set(listOf("a", "b"), true)
        assertEquals("a", list.tab(false))
        assertEquals(listOf(0, 1, 0, 0), spoken)
        assertEquals("b", list.tab(false))
        assertEquals(listOf(0, 1, 0, 0, 1), spoken)
    }
}
