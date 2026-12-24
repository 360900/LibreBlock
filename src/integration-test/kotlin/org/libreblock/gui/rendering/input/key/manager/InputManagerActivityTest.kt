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

package org.libreblock.gui.rendering.input.key.manager

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.events.input.FileDropEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.frame.LostFocusPause
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.reload.ResourceReloadManager
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.modding.event.events.Event
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["gui"])
class InputManagerActivityTest {

    private fun context(): RenderContext {
        val context = GuiRenderTestUtil.create().context
        context::events.forceSet(EventMaster())
        context::window.forceSet(DummyWindow(context))
        context::reloadManager.forceSet(ResourceReloadManager())
        context.environment = RenderEnvironment(createProfiles(), SessionAssetsManager::class.java.allocate(), null)
        return context
    }

    private fun overlayInput(): Pair<RenderContext, InputManager> {
        val context = context()
        context.reloadManager.requestReload(ResourceReloadManager.ReloadReason.MANUAL)
        assertTrue(context.overlayActive)
        return context to InputManager(context).apply { init() }
    }

    private fun assertInput(event: (RenderContext) -> Event) {
        val (context, input) = overlayInput()
        Thread.sleep(2)
        assertTrue(MonotonicClock.millis > 0L)
        assertEquals(input.activity.latest, 0L)
        context.events.fire(event(context))
        assertTrue(input.activity.latest > 0L)
    }

    fun `mouse buttons update the input time under the loading overlay`() = assertInput { KeyInputEvent(it, KeyCodes.MOUSE_BUTTON_RIGHT, KeyChangeTypes.PRESS) }

    fun `scrolling updates the input time under the loading overlay`() = assertInput { MouseScrollEvent(it, Vec2f(0.0f, 1.0f)) }

    fun `focused mouse movement updates the input time under the loading overlay`() = assertInput { MouseMoveEvent(it, Vec2f(5.0f, 5.0f), Vec2f(1.0f, 0.0f)) }

    fun `file drops update the input time`() = assertInput { FileDropEvent(it, emptyList(), 0) }

    fun `still mouse does not update the input time`() {
        val (context, input) = overlayInput()
        context.events.fire(MouseMoveEvent(context, Vec2f(5.0f, 5.0f), Vec2f.EMPTY))
        assertEquals(input.activity.latest, 0L)
    }

    private fun awaitFrames(context: RenderContext, frames: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out" }
            Thread.sleep(20)
        }
    }

    /** Waits past the lost focus delay while frames keep rendering. */
    private fun awaitFocusDelay(context: RenderContext) {
        val end = MonotonicClock.millis + LostFocusPause.DELAY * 2
        while (MonotonicClock.millis <= end) awaitFrames(context, 1)
        awaitFrames(context)
    }

    private class Fixture(val client: Client) {
        val context get() = client.context
        val screens get() = context.renderer[GUIRenderer]!!.gui.screens
        val window get() = context.window as DummyWindow
        var session: PlaySession? = null

        fun focus(focused: Boolean) = context.rendering.runOnRenderThread { window.focused = focused }

        fun play() {
            val play = createSession().also { session = it }
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            play.state = PlaySessionStates.LOADING
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
        }
    }

    private fun client(test: Fixture.() -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = true })
        val fixture = Fixture(client)
        try {
            client.start(audio = false, assets = false)
            fixture.test()
        } finally {
            client.stop()
            fixture.session?.assets?.unload()
        }
    }

    private fun Fixture.playing() {
        play()
        await { client.state == ClientStates.PLAYING }
    }

    fun `losing focus while playing opens the pause screen`() = client {
        playing()
        awaitFrames(context)
        assertTrue(screens.isEmpty())
        focus(false)
        await { screens.singleOrNull() is PauseMenu }
    }

    fun `a focused window does not pause`() = client {
        playing()
        awaitFocusDelay(context)
        assertTrue(screens.isEmpty())
    }

    fun `mouse look requires capture unless the cursor is never caught`() = client {
        playing()
        assertTrue(context.rendering.runOnRenderThread {
            val player = session!!.player
            val input = context.input
            val cursorCatch = RenderingOptions.cursorCatch
            try {
                window.focused = false
                input.handler.handler = InputTestUtil.Handler
                input.handler.handler = null
                window.focused = true
                assertEquals(window.cursorMode, CursorModes.NORMAL)
                val yaw = player.physics.rotation.yaw
                fun move() {
                    context.events.fire(MouseMoveEvent(context, Vec2f(100.0f, 0.0f), Vec2f(100.0f, 0.0f)))
                    input.draw()
                }
                move()
                assertEquals(player.physics.rotation.yaw, yaw)
                RenderingOptions.cursorCatch = false
                input.handler.handler = InputTestUtil.Handler
                move()
                assertEquals(player.physics.rotation.yaw, yaw)
                input.handler.handler = null
                assertEquals(window.cursorMode, CursorModes.NORMAL)
                move()
                assertEquals(player.physics.rotation.yaw, yaw + 15.0f, 0.0001f)
                input.handler.toggleCursor()
                move()
                assertEquals(player.physics.rotation.yaw, yaw + 30.0f, 0.0001f)
            } finally {
                RenderingOptions.cursorCatch = cursorCatch
            }
        })
    }

    fun `holding attack asks for a caught cursor unless the cursor is never caught`() = client {
        playing()
        assertTrue(context.rendering.runOnRenderThread {
            val grabbed = session!!.camera.interactions.mouseGrabbed
            val input = context.input
            val cursorCatch = RenderingOptions.cursorCatch
            try {
                window.focused = true
                input.handler.handler = null
                window.cursorMode = CursorModes.DISABLED
                assertTrue(grabbed())
                window.cursorMode = CursorModes.NORMAL
                assertFalse(grabbed())
                RenderingOptions.cursorCatch = false
                assertTrue(grabbed())
                input.handler.handler = InputTestUtil.Handler
                assertFalse(grabbed())
            } finally {
                input.handler.handler = null
                RenderingOptions.cursorCatch = cursorCatch
            }
        })
    }

    fun `the lost focus pause runs on frames without a session`() = client {
        assertNull(context.session)
        val before = screens.toList()
        focus(false)
        awaitFocusDelay(context)
        assertNull(context.session)
        assertEquals(screens, before)
        // Unfocused past the delay since the title frames, so the first play frames pause.
        playing()
        await { screens.singleOrNull() is PauseMenu }
    }
}
