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

package org.libreblock.gui.rendering.gui.widgets

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookElement
import org.libreblock.gui.rendering.gui.widgets.Composition.Block
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of spec other/gaps-8 Part 2. */
class PreeditTest {
    private var now = 0L

    private class Source(override var stored: Composition?, override var screenOpen: Boolean = true) : CompositionSource

    private fun box(source: CompositionSource): EditBoxModel = EditBoxModel(0, 0, 150, 20, GlyphWidths { 6f }) { now }.apply { compositions = source }

    @Test
    fun `selection inside the text splits three blocks`() {
        val composition = Composition.convert("にほん", 1, 1)!!
        assertEquals(listOf(Block(0, 1, false), Block(1, 2, true), Block(2, 3, false)), composition.blocks)
        assertEquals(listOf(Block(1, 2, true)), composition.underlined)
        assertEquals(1, composition.caret)
    }

    @Test
    fun `negative start puts the caret at the end`() {
        val composition = Composition.convert("にほん", -1, 0)!!
        assertEquals(listOf(Block(0, 3, true)), composition.blocks)
        assertEquals(composition.blocks, composition.underlined)
        assertEquals(3, composition.caret)
    }

    @Test
    fun `empty selection after the caret is one block`() {
        val composition = Composition.convert("にほん", 3, 2)!!
        assertEquals(listOf(Block(0, 3, true)), composition.blocks)
        assertEquals(3, composition.caret)
    }

    @Test
    fun `caret counts code points and measures utf-16 units`() {
        assertEquals(3, Composition.convert("a😀b", 2, 0)!!.caret)
    }

    @Test
    fun `empty text is no composition`() {
        assertNull(Composition.convert("", 0, 0))
        assertNull(Composition.convert(null, 0, 0))
    }

    @Test
    fun `wrapping selection end fails`() {
        assertFailsWith<IndexOutOfBoundsException> { Composition.convert("ab", 1, Int.MAX_VALUE) }
    }

    @Test
    fun `clause sizes of the windowing library`() {
        val composition = Composition.of("にほん".codePoints().toArray(), intArrayOf(1, 1, 1), 1, 2)!!
        assertEquals(listOf(Block(0, 1, false), Block(1, 2, true), Block(2, 3, false)), composition.blocks)
        assertEquals(3, Composition.of("にほん".codePoints().toArray(), intArrayOf(3), 0, 3)!!.caret)
    }

    @Test
    fun `focus moves the stored composition to the clicked box`() {
        val stored = Composition.convert("か", -1, 0)
        val source = Source(stored)
        val a = box(source)
        val b = box(source)
        a.setFocused(true)
        assertSame(stored, a.preedit.composition)
        a.setFocused(false)
        b.setFocused(true)
        assertNull(a.preedit.composition)
        assertSame(stored, b.preedit.composition)
    }

    @Test
    fun `making an arrow focused box editable delivers no composition`() {
        val source = Source(Composition.convert("か", -1, 0))
        val box = box(source)
        box.editable = false
        box.setFocused(true, InputType.KEYBOARD_ARROW)
        assertNull(box.preedit.composition)
        box.preedit.receive(Composition.convert("x", -1, 0))
        box.editable = true
        assertFalse(box.editMode)
        assertNull(box.preedit.composition)
    }

    @Test
    fun `focusing again delivers the composition again and restarts the blink`() {
        val stored = Composition.convert("か", -1, 0)
        val box = box(Source(stored))
        box.setFocused(true)
        now = 300
        assertFalse(box.preedit.caretShown())
        box.preedit.receive(null)
        box.setFocused(true)
        assertSame(stored, box.preedit.composition)
        assertEquals(300, box.preedit.since)
        assertTrue(box.preedit.caretShown())
    }

    @Test
    fun `a box that cannot lose focus keeps its composition`() {
        val stored = Composition.convert("か", -1, 0)
        val box = box(Source(stored))
        box.setFocused(true)
        box.canLoseFocus = false
        box.setFocused(false)
        assertTrue(box.focused)
        assertSame(stored, box.preedit.composition)
    }

    @Test
    fun `no handoff without a screen`() {
        val box = box(Source(Composition.convert("か", -1, 0), screenOpen = false))
        box.setFocused(true)
        assertNull(box.preedit.composition)
    }

    @Test
    fun `creative inventory passes compositions only on the search tab`() {
        assertFalse(CreativeScreen.composes(searchTab = false, ignoring = false))
        assertFalse(CreativeScreen.composes(searchTab = true, ignoring = true))
        assertTrue(CreativeScreen.composes(searchTab = true, ignoring = false))
        assertFalse(RecipeBookElement.composes(visible = true, spectator = true, ignoring = false))
        assertTrue(RecipeBookElement.composes(visible = true, spectator = false, ignoring = false))
    }

    @Test
    fun `multi-line popup anchors at the unscrolled cursor`() {
        val box = MultiLineEditModel(0, 0, 100, 36, GlyphWidths { 6f })
        box.compositions = Source(Composition.convert("か", -1, 0))
        box.setValue((1..8).joinToString("\n") { "line" })
        box.scroll.amount = 18.0
        box.setFocused(true)
        val (_, y) = box.compositionAnchor()!!
        val visible = box.cursorPosition().second - box.scroll.amount.toInt()
        assertEquals(visible + 18, y)
    }
}
