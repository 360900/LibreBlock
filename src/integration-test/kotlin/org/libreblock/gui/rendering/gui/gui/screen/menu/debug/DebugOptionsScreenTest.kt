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
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Debug GUI scale slider: whole-value steps and snapping on release. */
@Test(groups = ["gui"])
class DebugOptionsScreenTest {

    private fun slider(screen: DebugOptionsScreen) = DebugOptionsScreen::class.java.getDeclaredField("scaleSlider").apply { isAccessible = true }.get(screen) as SliderElement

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
}
