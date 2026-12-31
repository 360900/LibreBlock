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

package org.libreblock.gui.rendering.gui.gui.screen.advancements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Advancements Done button highlight and arrow focus. */
@Test(groups = ["gui"])
class AdvancementsScreenFocusTest {

    private fun screen(): Pair<GUIRenderer, AdvancementsScreen> {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f))
        return Pair(renderer, AdvancementsScreen(renderer))
    }

    fun `focused done button draws the highlighted sprite`() {
        val (renderer, screen) = screen()
        ScreenSpriteTestUtil.loadButton(renderer.context.requireSession(), renderer)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "hovered")
    }

    fun `arrow keys focus the done button`() {
        val (_, screen) = screen()
        assertFalse(screen.narratables().single().focused)
        screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertTrue(screen.narratables().single().focused)
    }

    fun `opening in keyboard mode focuses the done button`() {
        val (renderer, screen) = screen()
        ScreenSpriteTestUtil.loadButton(renderer.context.requireSession(), renderer)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onOpen()
        assertTrue(screen.narratables().single().focused)
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "hovered")
    }

    fun `opening in mouse mode focuses nothing`() {
        val (renderer, screen) = screen()
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.onOpen()
        assertFalse(screen.narratables().single().focused)
    }

    fun `rebuilding in keyboard mode focuses the done button`() {
        val (renderer, screen) = screen()
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.onOpen()
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        screen.onGuiResize()
        assertTrue(screen.narratables().single().focused)
    }

    fun `rebuilding in mouse mode drops the focus`() {
        val (renderer, screen) = screen()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onOpen()
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.onGuiResize()
        assertFalse(screen.narratables().single().focused)
    }
}
