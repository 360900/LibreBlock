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
import org.libreblock.gui.rendering.gui.gui.screen.GuiNineSliceTestCases
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser
import org.junit.jupiter.api.Test
import kotlin.test.*

class WidgetControlsTest {
    private val glyphs = GlyphWidths { 6f }

    @Test
    fun `nine slice keeps height and tiles the centre`() {
        val sprite = GuiSpriteScaling.NineSlice(200, 20, 3, 3, 3, 3)
        assertEquals(listOf(
            SpritePiece(0, 0, 3, 20, 0, 0, 3, 20),
            SpritePiece(3, 0, 144, 20, 3, 0, 147, 20),
            SpritePiece(147, 0, 3, 20, 197, 0, 200, 20),
        ), sprite.pieces(0, 0, 150, 20, 200, 20))
        assertEquals(listOf(SpritePiece(0, 0, 200, 20, 0, 0, 200, 20)), sprite.pieces(0, 0, 200, 20, 200, 20))
    }

    @Test
    fun `nine slice borders are limited to half the target`() {
        val pieces = GuiSpriteScaling.NineSlice(200, 20, 3, 3, 3, 3).pieces(0, 0, 4, 4, 200, 20)
        assertEquals(4, pieces.size)
        assertTrue(pieces.all { it.width == 2 && it.height == 2 })
        assertEquals(listOf(Pair(0, 0), Pair(2, 0), Pair(0, 2), Pair(2, 2)), pieces.map { Pair(it.x, it.y) })
    }

    @Test
    fun `nine slice and tile piece drawing order`() {
        val nine = GuiSpriteScaling.NineSlice(200, 20, 3, 3, 3, 3).pieces(0, 0, 100, 10, 200, 20)
        assertEquals(
            listOf(listOf(0, 0, 3, 3), listOf(3, 0, 94, 3), listOf(97, 0, 3, 3), listOf(0, 7, 3, 3), listOf(3, 7, 94, 3), listOf(97, 7, 3, 3), listOf(0, 3, 3, 4), listOf(3, 3, 94, 4), listOf(97, 3, 3, 4)),
            nine.map { listOf(it.x, it.y, it.width, it.height) },
        )
        val tile = GuiSpriteScaling.Tile(16, 16).pieces(0, 0, 40, 20, 16, 16)
        assertEquals(
            listOf(listOf(0, 0, 16, 16), listOf(0, 16, 16, 4), listOf(16, 0, 16, 16), listOf(16, 16, 16, 4), listOf(32, 0, 8, 16), listOf(32, 16, 8, 4)),
            tile.map { listOf(it.x, it.y, it.width, it.height) },
        )
    }

    private fun scaling(json: String?) = GuiSpriteScaling.of(TextureMetadataParser.parseForSprite(json?.toByteArray(), true).gui.scaling)

    @Test
    fun `sprite scaling metadata`() {
        assertEquals(GuiSpriteScaling.Stretch, scaling(null))
        assertEquals(GuiSpriteScaling.Tile(16, 8), scaling("""{"gui":{"scaling":{"type":"tile","width":16,"height":8}}}"""))
        for (case in GuiNineSliceTestCases.valid) {
            assertEquals(GuiSpriteScaling.NineSlice(case.width, case.height, case.left, case.top, case.right, case.bottom, case.stretchInner), scaling("""{"gui":{"scaling":${case.scaling}}}"""), case.name)
        }
        assertFailsWith<IllegalArgumentException> { GuiSpriteScaling.NineSlice(6, 6, 3, 1, 3, 1) }
    }

    @Test
    fun `scrolling label test vectors`() {
        assertEquals(25, ScrollingLabel.buttonTextLeft(0, 100, 50, 0))
        assertEquals(6, ScrollingLabel.textTop(0, 20))
        assertEquals(12.0, ScrollingLabel.period(24))
        assertEquals(-22, ScrollingLabel.buttonTextLeft(0, 100, 120, 0))
        assertEquals(-22, ScrollingLabel.buttonTextLeft(0, 100, 120, 12_000))
        assertEquals(-10, ScrollingLabel.buttonTextLeft(0, 100, 120, 3_000))
        assertEquals(2, ScrollingLabel.buttonTextLeft(0, 100, 120, 6_000))
        assertEquals(3.0, ScrollingLabel.period(4))
        assertEquals(0, ScrollingLabel.textLeft(0, 100, 0, 50, 0))
    }

    @Test
    fun `inactive label colour only fills in`() {
        assertEquals(0xA0A0A0, ScrollingLabel.inactiveColor(null))
        assertEquals(0xFF5555, ScrollingLabel.inactiveColor(0xFF5555))
    }

    @Test
    fun `button sprites and placements`() {
        assertEquals(minecraft("widget/button"), ButtonWidgets.background(enabled = true, highlighted = false))
        assertEquals(minecraft("widget/button_highlighted"), ButtonWidgets.background(enabled = true, highlighted = true))
        assertEquals(minecraft("widget/button_disabled"), ButtonWidgets.background(enabled = false, highlighted = true))
        assertEquals(minecraft("widget/locked_button_disabled"), ButtonWidgets.lock(locked = true, enabled = false, highlighted = true))
        assertEquals(minecraft("widget/unlocked_button_highlighted"), ButtonWidgets.lock(locked = false, enabled = true, highlighted = true))
        assertEquals(Pair(72, 9), ButtonWidgets.loadingIcon(0, 0, 150, 20))
        assertEquals(Pair(13, 13), ButtonWidgets.iconOnly(10, 10, 20, 20, 15, 15))
        assertEquals(Pair(133, 3), ButtonWidgets.textWithIcon(0, 0, 150, 20, 15, 15, 40, offsetIcon = true).third)
        assertEquals(Pair(99, 3), ButtonWidgets.textWithIcon(0, 0, 150, 20, 15, 15, 40, offsetIcon = false).third)
        assertNull(ButtonWidgets.friendsBadge(active = true, requests = 0))
        assertEquals(minecraft("notification/5"), ButtonWidgets.friendsBadge(active = true, requests = 5))
        assertEquals(minecraft("notification/more"), ButtonWidgets.friendsBadge(active = true, requests = 6))
        assertEquals(Pair(15, -3), ButtonWidgets.friendsBadgePosition(0, 0, 20))

        val a = minecraft("a")
        val b = minecraft("b")
        val c = minecraft("c")
        assertEquals(b, WidgetSprites.of(a, b)[false, true])
        assertEquals(b, WidgetSprites.of(a, b, c)[false, true])
        assertEquals(c, WidgetSprites.of(a, b, c)[true, true])
    }

    @Test
    fun `checkbox test vectors`() {
        val single = CheckboxLayout("a".repeat(16) + "aaaa", glyphs)
        assertEquals(141, single.width)
        val hundred = CheckboxLayout("label", GlyphWidths { 20f })
        assertEquals(Pair(121, 17), Pair(hundred.width, hundred.height))
        assertEquals(Pair(21, 4), hundred.labelPosition(0, 0))
        assertNull(CheckboxLayout("label", GlyphWidths { 20f }, tooltip = "tip").tooltip)

        val wrapped = CheckboxLayout("aaaa bbbb cccc dddd eeee", glyphs, maxWidth = 60, tooltip = "tip")
        assertEquals(listOf("aaaa bbbb", "cccc d..."), wrapped.lines)
        assertEquals(18, wrapped.height)
        assertEquals("tip", wrapped.tooltip)
        assertEquals(minecraft("widget/checkbox_selected_highlighted"), CheckboxLayout.sprite(checked = true, highlighted = true))
        assertEquals(minecraft("widget/checkbox"), CheckboxLayout.sprite(checked = false, highlighted = false))
    }

    @Test
    fun `slider test vectors`() {
        var clicks = 0
        val slider = SliderModel(0, 150, 0.0) { clicks++ }
        slider.press(75.0)
        assertEquals(0.5, slider.value)
        assertEquals(71, slider.handleX)
        assertEquals(0, clicks)
        slider.release()
        assertEquals(1, clicks)
        slider.press(2.0)
        assertEquals(0.0, slider.value)
        slider.release()

        slider.setValue(0.5)
        slider.setFocused(true, InputType.MOUSE)
        assertTrue(slider.adjustMode)
        assertTrue(slider.onKey(WidgetKeys.SC_RIGHT))
        assertEquals(0.5 + 1.0 / 142, slider.value, 1e-12)
        slider.setFocused(false, InputType.MOUSE)
        assertFalse(slider.adjustMode)

        slider.setFocused(true, InputType.KEYBOARD_ARROW)
        assertFalse(slider.adjustMode)
        assertFalse(slider.onKey(WidgetKeys.SC_RIGHT))
        assertTrue(slider.onKey(WidgetKeys.SC_ENTER))
        assertTrue(slider.adjustMode)
        assertEquals(SliderModel.HANDLE_HIGHLIGHTED_SPRITE, slider.handleSprite(active = true, hovered = false, InputType.KEYBOARD_ARROW))
        assertEquals(SliderModel.TRACK, slider.trackSprite(active = true, InputType.KEYBOARD_ARROW))
        slider.onKey(WidgetKeys.SC_SPACE)
        assertEquals(SliderModel.TRACK_HIGHLIGHTED, slider.trackSprite(active = true, InputType.KEYBOARD_ARROW))
    }

    @Test
    fun `option slider writes after 600 ms`() {
        var now = 0L
        var stored = 0.0
        val writes = mutableListOf<Double>()
        val slider = OptionSliderModel(0, 150, 0.0, applyImmediately = false, clock = { now }, write = { writes += it; stored = it }, stored = { stored })
        slider.press(75.0)
        now = 599
        slider.frame()
        assertTrue(writes.isEmpty())
        now = 600
        slider.frame()
        assertEquals(listOf(0.5), writes)

        val steps = OptionSliderModel(0, 150, 0.5, applyImmediately = true, clock = { now }, discreteStep = { v, forward -> if (forward) v + 0.25 else v - 0.25 }, write = { stored = it }, stored = { stored })
        steps.setFocused(true, InputType.KEYBOARD_TAB)
        steps.onKey(WidgetKeys.SC_RIGHT)
        assertEquals(0.75, steps.value)
        assertEquals(0.75, stored)
    }

    @Test
    fun `cycle button test vectors`() {
        var clicks = 0
        val cycle = CycleModel(listOf("A", "B", "C"), "A", playClick = { clicks++ })
        cycle.press(shift = false, alt = false)
        assertEquals("B", cycle.value)
        cycle.press(shift = true, alt = false)
        assertEquals("A", cycle.value)
        cycle.press(shift = true, alt = false)
        assertEquals("C", cycle.value)
        assertEquals(3, clicks)

        val wheel = CycleModel(listOf("A", "B", "C"), "A", playClick = { clicks++ })
        assertTrue(wheel.wheel(1.0))
        assertEquals("C", wheel.value)
        assertTrue(wheel.wheel(0.0))
        assertEquals(3, clicks)

        val absent = CycleModel(listOf("A", "B", "C"), "X")
        assertEquals(-1, absent.index)
        absent.press(shift = false, alt = false)
        assertEquals(0, absent.index)
        assertEquals("A", absent.value)

        val alternate = CycleModel(listOf("A", "B", "C"), "C", alternate = listOf("x", "y"))
        alternate.press(shift = false, alt = true)
        assertEquals("y", alternate.value)
    }
}
