/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Keyboard focus navigation and Escape in an options screen (ui/controls statements 17, 71 and 72, ui/widgets statements 14 to 18). */
@Test(groups = ["rendering"])
class ScreenFocusInputTest {

    fun `tab and arrows move focus and escape closes on press`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)

            fire(context) { guiRenderer.gui.push(AccessibilityMenu) }
            awaitFrames(context, 2)
            val screen = screen<AccessibilityMenu>(guiRenderer)!!

            key(context, KeyCodes.KEY_TAB)
            val first = screen.focusedElement
            assertNotNull(first)
            assertSame(first, screen.widgets[1])

            key(context, KeyCodes.KEY_RIGHT)
            assertSame(screen.focusedElement, screen.widgets[2])
            key(context, KeyCodes.KEY_DOWN)
            assertSame(screen.focusedElement, screen.widgets[6])
            repeat(6) { key(context, KeyCodes.KEY_DOWN) }
            assertSame(screen.focusedElement, screen.widgets[18])
            assertTrue(OptionsListScreen::class.java.getDeclaredField("scroll").apply { isAccessible = true }.getDouble(screen) > 0.0)

            fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)) }
            key(context, KeyCodes.KEY_TAB)
            fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)) }
            assertNotNull(screen.focusedElement)

            fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)) }
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
            fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE)) }
            awaitFrames(context, 2)
            assertTrue(screen<TitleScreen>(guiRenderer) != null)
        } finally {
            client.stop()
        }
    }

    /** ui/widgets statements 7 and 10: a widget focused before the pointer enters the screen, as the onboarding screen's Narrator button, is not drawn highlighted once focus moves on. */
    fun `focus moved after the pointer entered clears the old highlight`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)

            fire(context) { guiRenderer.gui.push(AccessibilityMenu) }
            awaitFrames(context, 2)
            val screen = screen<AccessibilityMenu>(guiRenderer)!!
            val first = screen.widgets[1] as AbstractButtonElement
            val scale = guiRenderer.guiScale.toFloat()
            fire(context) { guiRenderer.onMouseMove(Vec2f(-5.0f, 20.0f) * scale) }
            awaitFrames(context, 1)
            fire(context) { screen.focus(first) }
            awaitFrames(context, 1)
            assertSame(screen.focusedElement, first)
            assertFalse(first.hovered)

            fire(context) { guiRenderer.onMouseMove(Vec2f(10.0f, 20.0f) * scale) }
            awaitFrames(context, 1)
            key(context, KeyCodes.KEY_TAB)
            assertNotSame(screen.focusedElement, first)
            assertFalse(first.hovered)

            fire(context) { screen.focus(first) }
            awaitFrames(context, 1)
            assertTrue(first.hovered)
            key(context, KeyCodes.KEY_TAB)
            assertNotSame(screen.focusedElement, first)
            assertFalse(first.hovered)
        } finally {
            client.stop()
        }
    }

    private fun key(context: RenderContext, code: KeyCodes) {
        fire(context) {
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.PRESS))
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.RELEASE))
        }
        awaitFrames(context, 1)
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
