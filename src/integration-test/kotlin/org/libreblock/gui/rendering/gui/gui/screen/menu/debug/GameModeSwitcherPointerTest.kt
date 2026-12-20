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
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.Frame
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.gui.rendering.title.TitleSpec
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The game mode switcher reads the window pointer at the current GUI scale and advances only on frames that draw it, also under the reload overlay. */
@Test(groups = ["rendering"])
class GameModeSwitcherPointerTest {
    private lateinit var context: RenderContext
    private lateinit var gui: GUIRenderer
    private lateinit var profiles: SelectedProfiles
    private lateinit var switcher: GameModeSwitcherScreen

    @Volatile
    private var now = 1_000_000L

    private fun run(test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        try {
            client.context.window.size = Vec2i(1280, 720)
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            context = client.context
            gui = context.renderer[GUIRenderer]!!
            onRenderThread {
                context.window.size = Vec2i(1280, 720)
                profiles.gui.scale = 3.0f
            }
            awaitFrames(2)
            assertEquals(gui.scaledSize, Vec2f(427.0f, 240.0f))
            test()
        } finally {
            TitleSpec.clock = { System.nanoTime() / 1_000_000L }
            client.stop()
        }
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        return session
    }

    /** Opens the switcher with the pointer resting where it is. */
    private fun open() {
        switcher = GameModeSwitcherScreen(gui)
        onRenderThread { gui.gui.push(switcher) }
        awaitFrames(3)
    }

    private fun onRenderThread(action: () -> Unit) {
        val latch = SimpleLatch(1)
        context.queue += {
            try {
                action()
            } finally {
                latch.dec()
            }
        }
        latch.await()
    }

    private fun awaitFrames(frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    /** Moves the window pointer the way the window reports it. */
    private fun point(x: Float, y: Float) = onRenderThread { context.events.fire(MouseMoveEvent(context, position = Vec2f(x, y), delta = Vec2f.EMPTY)) }

    private fun guiScale(scale: Int) = onRenderThread { profiles.gui.scale = scale.toFloat() }

    private val drawn get() = GameModeSwitcherScreen::class.java.getDeclaredField("drawn").apply { isAccessible = true }.get(switcher) as Frame

    private fun slot(mode: Gamemodes) = listOf(GameModeSwitcherScreen.ORDER.indexOf(mode))

    /** Window (720, 320) is GUI (240, 106) at the automatic scale 3, on the adventure slot, and GUI (360, 160) at scale 2, on the spectator slot. */
    fun `a resting pointer re-highlights the slot under it after a GUI scale change`() = run {
        point(720.0f, 320.0f)
        open()
        val default = switcher.selected
        awaitFrames(3)
        assertEquals(switcher.selected, default)
        guiScale(2)
        awaitFrames(3)
        assertEquals(gui.guiScale, 2)
        assertEquals(switcher.selected, Gamemodes.SPECTATOR)
    }

    fun `hover is live while the reload overlay fades in`() = run {
        TitleSpec.clock = { now }
        point(0.0f, 0.0f)
        open()
        assertNotEquals(switcher.selected, Gamemodes.ADVENTURE)
        val pointer = gui.currentMousePosition
        onRenderThread { gui.showReload(true, { false }) }
        awaitFrames(2)
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.FADE_IN)
        point(720.0f, 320.0f)
        awaitFrames(3)
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.FADE_IN)
        assertEquals(switcher.selected, Gamemodes.ADVENTURE)
        assertEquals(gui.currentMousePosition, pointer)
        onRenderThread { gui.hideReload() }
    }

    fun `a resize under the reload overlay draws first without selection and hover waits for the overlay to go`() = run {
        TitleSpec.clock = { now }
        point(0.0f, 0.0f)
        open()
        val default = switcher.selected
        assertNotEquals(default, Gamemodes.SPECTATOR)
        assertEquals(drawn, Frame(default, slot(default)))
        val pointer = gui.currentMousePosition
        val done = AtomicBoolean(false)
        onRenderThread { gui.showReload(false, { done.get() }) }
        awaitFrames(2)
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.COVERED)

        guiScale(2)
        point(720.0f, 320.0f)
        awaitFrames(3)
        assertEquals(switcher.selected, default)
        done.set(true)
        val overlay = gui.overlay!!
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (overlay.state.fadeOutStart < 0) {
            check(!timeout.hasPassedNow()) { "The reload did not finish" }
            Thread.sleep(20)
        }
        awaitFrames(3)
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.COVERED)
        assertEquals(drawn, Frame(default, slot(default)))

        val frames = Collections.synchronizedList(ArrayList<Frame>())
        TitleSpec.clock = { frames += drawn; now }
        now = overlay.state.fadeOutStart + 1000L
        awaitFrames(4)
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.FADE_OUT)
        val shown = synchronized(frames) { frames.filterIndexed { index, frame -> index == 0 || frames[index - 1] != frame } }
        assertEquals(shown, listOf(Frame(default, slot(default)), Frame(default, emptyList()), Frame(default, slot(default))))
        assertEquals(switcher.selected, default)
        assertEquals(gui.currentMousePosition, pointer)

        now = overlay.state.fadeOutStart + 2000L
        awaitFrames(2)
        assertNull(gui.overlay)
        assertNull(gui.overlayPhase)
        assertEquals(switcher.selected, Gamemodes.SPECTATOR)
    }
}
