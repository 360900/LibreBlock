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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.junit.jupiter.api.Test
import kotlin.test.*

class TooltipTextWidgetsTest {
    private val glyphs = GlyphWidths { 6f }

    @Test
    fun `beside the cursor placement`() {
        assertEquals(Pair(112, 88), TooltipPlacement.besideCursor(100, 100, 80, 8, 400, 300))
        assertEquals(Rect(100, 76, 104, 32), TooltipLayout.frame(112, 88, 80, 8))
        assertEquals(Pair(298, -7), TooltipPlacement.besideCursor(390, 5, 80, 8, 400, 300))
        assertEquals(Pair(112, 269), TooltipPlacement.besideCursor(100, 295, 80, 28, 400, 300))
        assertEquals(4, TooltipPlacement.besideCursor(30, 100, 200, 8, 200, 300).first)
    }

    @Test
    fun `hover placement`() {
        assertEquals(Pair(298, -7), TooltipPlacement.hover(390, 5, 80, 8, 400, 300, null))
        assertEquals(Pair(132, 120), TooltipPlacement.hover(120, 105, 80, 18, 400, 300, Rect(100, 100, 150, 20)))
        assertEquals(Pair(132, 25), TooltipPlacement.hover(120, 10, 80, 8, 400, 300, Rect(100, 0, 60, 24)))
        assertEquals(Pair(298, 25), TooltipPlacement.hover(390, 10, 80, 8, 400, 300, Rect(340, 0, 60, 24)))
        assertEquals(Pair(132, 234), TooltipPlacement.hover(120, 265, 80, 18, 400, 300, Rect(100, 260, 150, 20)))
    }

    @Test
    fun `menu placement`() {
        assertEquals(12, TooltipPlacement.menuOffset(108, 100, 20))
        assertEquals(Pair(132, 120), TooltipPlacement.menu(120, 105, 80, 18, 400, 300, Rect(100, 100, 150, 20)))
        assertEquals(10, TooltipPlacement.menuOffset(268, 280, 20))
        assertEquals(Pair(132, 234), TooltipPlacement.menu(120, 265, 80, 18, 400, 300, Rect(100, 260, 150, 20)))
        assertEquals(Pair(258, 120), TooltipPlacement.menu(350, 105, 80, 18, 400, 300, Rect(300, 100, 90, 20)))
        assertEquals(0, TooltipPlacement.menuOffset(10, 0, 0))
    }

    @Test
    fun `keyboard placement`() {
        assertEquals(Pair(103, 124), TooltipPlacement.keyboard(80, 18, 400, 300, Rect(100, 100, 150, 20)))
        assertEquals(Pair(103, 248), TooltipPlacement.keyboard(80, 18, 400, 300, Rect(100, 270, 150, 20)))
        assertEquals(Pair(307, 124), TooltipPlacement.keyboard(80, 18, 400, 300, Rect(350, 100, 40, 20)))
    }

    @Test
    fun `keyboard focus places at the widget, not at the mouse`() {
        assertEquals(Pair(103, 124), TooltipPlacement.place(0, 0, 80, 18, 400, 300, Rect(100, 100, 150, 20), true))
        assertEquals(Pair(103, 248), TooltipPlacement.place(0, 0, 80, 18, 400, 300, Rect(100, 270, 150, 20), true))
        assertEquals(Pair(132, 120), TooltipPlacement.place(120, 105, 80, 18, 400, 300, Rect(100, 100, 150, 20), false))
        assertEquals(Pair(112, 88), TooltipPlacement.place(100, 100, 80, 8, 400, 300, null, true))
    }

    @Test
    fun sizing() {
        val plain = TooltipLayout(listOf(70, 80))
        assertEquals(Pair(80, 18), Pair(plain.width, plain.height))

        val item = TooltipLayout(listOf(50, 40, 30), titleCount = 1)
        assertEquals(30, item.height)
        assertEquals(listOf(0, 12, 22), item.offsets)

        val image = TooltipLayout(listOf(50), titleCount = 1, image = TooltipComponent(16, 16))
        assertEquals(1, image.components.indexOf(TooltipComponent(16, 16)))
        assertEquals(26, image.height)
        assertEquals(12, image.offsets[1])

        val onlyImage = TooltipLayout(emptyList(), image = TooltipComponent(20, 16))
        assertEquals(1, onlyImage.components.size)
        assertEquals(14, onlyImage.height)
        assertTrue(TooltipLayout(emptyList()).empty)
        assertEquals(1, TooltipLayout(listOf(10, 10, 10), titleCount = 0, image = TooltipComponent(5, 5)).components.indexOf(TooltipComponent(5, 5)))
    }

    @Test
    fun `wraps and sprites`() {
        assertEquals(170, TooltipLayout.WRAP)
        assertEquals(200, TooltipLayout.hoverWrap(300))
        assertEquals(427, TooltipLayout.hoverWrap(854))
        assertEquals(Pair(minecraft("tooltip/background"), minecraft("tooltip/frame")), TooltipLayout.sprites(null))
        assertEquals(Pair(ResourceLocation("ns", "tooltip/fancy_background"), ResourceLocation("ns", "tooltip/fancy_frame")), TooltipLayout.sprites(ResourceLocation("ns", "fancy")))
    }

    @Test
    fun `showing and one tooltip per frame`() {
        val state = TooltipState({ 0L })
        assertTrue(state.update(hovered = true, focused = false, InputType.MOUSE))
        assertTrue(state.update(hovered = false, focused = true, InputType.KEYBOARD_TAB))
        assertFalse(state.update(hovered = false, focused = true, InputType.MOUSE))

        val frame = TooltipFrame<String>()
        frame.offer("first", focused = false)
        frame.offer("second", focused = false)
        assertEquals("first", frame.offered)
        frame.offer("focused", focused = true)
        frame.offer("later", focused = false)
        frame.offerHoverText("hover")
        assertEquals("focused", frame.offered)
        frame.clear()
        frame.offerHoverText("hover")
        assertEquals("hover", frame.offered)
    }

    @Test
    fun `string and multi line text widgets`() {
        assertEquals(15, TextWidgets.stringTop(10, 20))
        assertEquals("abcdefghij", TextWidgets.clamped("abcdefghij", 60, glyphs))
        assertEquals("abcdefg...", TextWidgets.clamped("abcdefghijk", 60, glyphs))
        assertEquals(50, TextWidgets.stringWidth(80, 50))
        assertEquals(80, TextWidgets.stringWidth(80, null))
        assertEquals(listOf("aaaa", "bbbb", "cccc"), TextWidgets.multiLine("aaaa bbbb cccc", glyphs, 30))
        assertEquals(listOf("aaaa", "b..."), TextWidgets.multiLine("aaaa bbbb cccc", glyphs, 30, maxRows = 2))
    }

    @Test
    fun `loading dots focusable text and popups`() {
        assertEquals("O o o", TextWidgets.loadingFrame(0))
        assertEquals("O o o", TextWidgets.loadingFrame(299))
        assertEquals("o O o", TextWidgets.loadingFrame(300))
        assertEquals("o o O", TextWidgets.loadingFrame(600))
        assertEquals("o O o", TextWidgets.loadingFrame(900))
        assertEquals("O o o", TextWidgets.loadingFrame(1200))
        assertEquals(Pair(78, 26), TextWidgets.focusableSize(listOf(50, 70)))
        assertEquals(0xA0A0A0, TextWidgets.focusableBorder(focused = false))
        assertEquals(0xFFFFFF, TextWidgets.focusableBorder(focused = true))
        assertNull(TextWidgets.focusableBorder(focused = false, alwaysBorder = false))
        assertEquals(214, PopupLayout.contentWidth())
        assertEquals(150, PopupLayout.buttonWidth(1))
        assertEquals(104, PopupLayout.buttonWidth(2))
    }
}
