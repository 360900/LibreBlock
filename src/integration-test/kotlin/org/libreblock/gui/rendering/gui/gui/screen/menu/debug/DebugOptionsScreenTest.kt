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

package org.libreblock.gui.rendering.gui.gui.screen.menu.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.layout.WidgetRow
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class DebugOptionsScreenTest {

    private fun slider(screen: DebugOptionsScreen) = DebugOptionsScreen::class.java.getDeclaredField("scaleSlider").apply { isAccessible = true }.get(screen) as SliderElement

    private fun list(screen: DebugOptionsScreen) = DebugOptionsScreen::class.java.getDeclaredField("list").apply { isAccessible = true }.get(screen) as ScrollListElement

    fun `rows start at whole GUI pixels on an odd screen size`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        scaledSize = Vec2f(427.0f, 241.0f)
        val screen = DebugOptionsScreen(this)
        screen.forceSilentApply()
        // a quad edge on a half GUI pixel samples the neighbouring texel at odd GUI scales
        val rows = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }.quads.map { it.start.x }.filter { it > 0.0f }
        assertTrue(rows.isNotEmpty())
        assertEquals(rows.filter { it != it.toInt().toFloat() }, emptyList<Float>())
    }

    fun `debug GUI scale slider steps whole values and snaps back on release`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val hud = environment.profiles.gui.hud
        hud.debugScale = 0
        val slider = slider(DebugOptionsScreen(this))
        slider.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 1)
        slider.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 0)
        slider.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, -1)
        slider.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, -1)
        slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 1)
        slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 1)

        hud.debugScale = 0
        slider.value = 0.0
        val x = 4.0f + (slider.size.x - 8.0f) * 0.75f
        slider.onMouseAction(Vec2f(x, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(hud.debugScale, 1)
        slider.onMouseAction(Vec2f(x, 10.0f), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertEquals(slider.value, 1.0)
    }

    fun `debug GUI scale slider keeps the Auto and Unchanged labels after changes`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val hud = environment.profiles.gui.hud
        hud.debugScale = -1
        val slider = slider(DebugOptionsScreen(this))
        fun label() = slider.textElement.chatComponent.message
        assertEquals(label(), "Debug GUI Scale: Unchanged")
        slider.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 0)
        assertEquals(label(), "Debug GUI Scale: Auto")
        slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 1)
        assertEquals(label(), "Debug GUI Scale: 1")
        slider.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 0)
        assertEquals(label(), "Debug GUI Scale: Auto")
        slider.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, -1)
        assertEquals(label(), "Debug GUI Scale: Unchanged")
        slider.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(hud.debugScale, 0)
        assertEquals(label(), "Debug GUI Scale: Auto")
    }

    fun `the Off and In Overlay buttons set the entry status with the mouse`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val entry = DebugOptionsScreen.visibleEntries("").first()
        context.debug[entry] = DebugEntryStatus.ALWAYS_ON
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val list = list(screen)
        val origin = screen.position(list)!!
        val row = list.items.first()
        val buttons = (row as WidgetRow).widgets
        fun clickAt(distanceFromRight: Float) {
            val point = origin + Vec2f(row.size.x - distanceFromRight, list.entryTop(0) + 10.0f)
            assertTrue(screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1))
            screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        }

        clickAt(144.0f)
        assertEquals(context.debug[entry], DebugEntryStatus.NEVER)
        assertEquals(list.focusedWidget, buttons[0])
        assertEquals(buttons.map { it.canFocus }, listOf(false, true, true))

        clickAt(86.0f)
        assertEquals(context.debug[entry], DebugEntryStatus.IN_OVERLAY)
        assertEquals(list.focusedWidget, buttons[1])
        assertEquals(buttons.map { it.canFocus }, listOf(true, false, true))
    }

    fun `arrows leave the entry list past its first and last row`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val list = list(screen)
        fun focused() = screen.narratables().single { it.focused }.element
        screen.focus(slider(screen))
        screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertSame(focused(), list)
        screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertSame(focused(), slider(screen))
        assertNull(list.focusedWidget)

        val presses = (1..list.items.size + 1).first {
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            focused() !== list
        }
        assertTrue(presses > 1)
        assertTrue(focused() is ButtonElement)
        assertNull(list.focusedWidget)
    }

    fun `an overflowing debug entry name scrolls inside its label area`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        context.font = GuiRenderTestUtil.font()
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val entries = DebugOptionsScreen.visibleEntries("")
        val row = list(screen).items[entries.indexOf(DebugEntries.CHUNK_GENERATION_STATS)]
        val left = 4.0f
        val right = row.size.x.toInt() - 174.0f // three buttons, two gaps, and 2 px of label padding
        fun glyphs() = RecordingGuiConsumer().also { row.forceRender(Vec2f.EMPTY, it, null) }.chars.filter { it.start.x < right + 2.0f }

        val previousClock = ScrollingLabel.clock
        try {
            ScrollingLabel.clock = { 0L }
            val outer = GuiAnimation.enter()
            val end = glyphs()
            assertTrue(GuiAnimation.leave(outer))
            assertEquals(end.maxOf { it.end.x }, right)

            val overflow = HudCanvas.width(this, TextComponent(DebugEntries.CHUNK_GENERATION_STATS.path)) - (right - left).toInt()
            ScrollingLabel.clock = { (ScrollingLabel.period(overflow) * 500).toLong() }
            val start = glyphs()
            assertEquals(start.minOf { it.start.x }, left)
            assertNotEquals(start.map { it.start.x }, end.map { it.start.x })
            assertTrue((start + end).all { it.start.x >= left && it.end.x <= right })
        } finally {
            ScrollingLabel.clock = previousClock
        }
    }
}
