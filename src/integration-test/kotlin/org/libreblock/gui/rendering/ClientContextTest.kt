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

package org.libreblock.gui.rendering

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.rendering.RenderLoader.loadBase
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class ClientContextTest {

    fun `open a screen without a session and handle input`() {
        val environment = ClientAssets.create(createProfiles())
        val rendering = Rendering(environment)
        val context = rendering.context
        context.window.size = Vec2i(1920, 1080)

        assertNull(context.session)
        assertTrue(context.window is DummyWindow)
        assertTrue(context.system is DummyRenderSystem)

        Rendering.runInContext(context) {
            val latch = SimpleLatch(1)
            context.loadBase(latch)
            latch.dec()
            latch.await()

            assertNotNull(context.font)
            val guiRenderer = context.renderer[GUIRenderer]
            assertNotNull(guiRenderer)
            assertNull(guiRenderer?.hud)

            guiRenderer!!.gui.pause()
            assertTrue(guiRenderer.gui.elementOrder.isEmpty())

            val screen = TestScreen(guiRenderer)
            guiRenderer.gui.push(screen)

            val position = Vec2f(context.window.size) / 2.0f
            // the first move after opening a screen is swallowed
            context.environment.events.fire(MouseMoveEvent(context, position = position, delta = Vec2f.EMPTY))
            context.environment.events.fire(MouseMoveEvent(context, position = position, delta = Vec2f.EMPTY))
            context.environment.events.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS))
            context.environment.events.fire(KeyInputEvent(context, KeyCodes.KEY_A, KeyChangeTypes.PRESS))

            assertEquals(screen.submits, 1)
            assertEquals(screen.keys, 1)

            repeat(3) {
                context.window.begin()
                context.framebuffer.update()
                context.framebuffer.clear()
                context.system.framebuffer = null
                context.system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
                context.renderer.draw()
                context.window.end()
            }

            context.unload()
        }
    }

    private class TestScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer) {
        var submits = 0
        var keys = 0

        init {
            this += ButtonElement(guiRenderer, "Test") { submits++ }
        }

        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            keys++
            return super.onKey(key, type)
        }
    }
}
