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
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class TitleScreenInputTest {

    fun `a single window mouse move reaches a title button`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(1920, 1080)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)

            val title = screen<TitleScreen>(guiRenderer)
            assertNotNull(title)
            val multiplayer = title!!.buttons[1]
            val position = buttonPosition(title, multiplayer)

            // exactly what GlfwWindow fires on the first pointer move over the button
            fire(context) { context.events.fire(MouseMoveEvent(context, position = windowPosition(guiRenderer, position), delta = Vec2f.EMPTY)) }
            awaitFrames(context, 1)
            assertTrue(multiplayer.hovered)

            fire(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE))
            }
            awaitFrames(context, 2)
            assertNotNull(screen<MultiplayerWarningScreen>(guiRenderer))

            fire(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE))
            }
            awaitFrames(context, 2)
            assertNotNull(screen<TitleScreen>(guiRenderer))
        } finally {
            client.stop()
        }
    }

    fun `mouse input survives an environment switch`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.context.window.size = Vec2i(1920, 1080)
            client.start(audio = false, assets = false)
            val context = client.context
            val events = context.events
            val guiRenderer = context.renderer[GUIRenderer]!!
            val window = context.window as DummyWindow

            replacement = ClientAssets.createIntegrated(client.profiles)
            client.applyEnvironment(replacement)
            assertSame(context.events, events)
            awaitFrames(context, 2)

            val title = screen<TitleScreen>(guiRenderer)
            assertNotNull(title)
            val multiplayer = title!!.buttons[1]
            val position = buttonPosition(title, multiplayer)

            window.fire(MouseMoveEvent(context, position = windowPosition(guiRenderer, position), delta = Vec2f.EMPTY))
            awaitFrames(context, 1)
            assertTrue(multiplayer.hovered)

            window.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS))
            window.fire(KeyInputEvent(context, KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE))
            awaitFrames(context, 2)
            assertNotNull(screen<MultiplayerWarningScreen>(guiRenderer))
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    fun `key input survives an environment switch`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.context.window.size = Vec2i(1920, 1080)
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val window = context.window as DummyWindow

            replacement = ClientAssets.createIntegrated(client.profiles)
            client.applyEnvironment(replacement)
            awaitFrames(context, 2)

            fire(context) { MultiplayerScreen.open(guiRenderer) }
            awaitFrames(context, 2)
            assertNotNull(screen<MultiplayerScreen>(guiRenderer))

            window.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS))
            window.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE))
            awaitFrames(context, 2)
            assertNotNull(screen<TitleScreen>(guiRenderer))
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    private fun buttonPosition(title: TitleScreen, button: TitleButtonElement): Vec2f {
        val x = title.size.x / 2.0f
        var y = 0.0f
        while (y < title.size.y) {
            val position = Vec2f(x, y)
            if (title.getAt(position)?.first === button) return position + Vec2f(0.0f, button.size.y / 2.0f)
            y += 1.0f
        }
        throw IllegalStateException("Button is not laid out")
    }

    private fun windowPosition(guiRenderer: GUIRenderer, local: Vec2f): Vec2f {
        val size = Vec2f(guiRenderer.context.window.size)
        return Vec2f(local.x * size.x / guiRenderer.scaledSize.x, local.y * size.y / guiRenderer.scaledSize.y)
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
