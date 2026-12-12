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

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Escape and F3 + F6 do nothing on the out-of-memory screen (other/gaps-8 statement 5). */
@Test(groups = ["rendering"])
class OutOfMemoryScreenInputTest {

    fun `escape and debug options keep the screen`() {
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

            fire(context) { guiRenderer.gui.open(OutOfMemoryScreen) }
            awaitFrames(context, 2)
            assertTrue(top(guiRenderer) is OutOfMemoryScreen)

            fire(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE))
            }
            awaitFrames(context, 2)
            assertTrue(top(guiRenderer) is OutOfMemoryScreen)

            fire(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F6, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F6, KeyChangeTypes.RELEASE))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
            }
            awaitFrames(context, 2)
            assertTrue(top(guiRenderer) is OutOfMemoryScreen)
            assertTrue(guiRenderer.gui.elementOrder.size == 1)
        } finally {
            client.stop()
        }
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun top(guiRenderer: GUIRenderer) = (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
