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

package org.libreblock.client

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsManager
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** An out-of-memory error while joining or playing reaches the main loop, which leaves the session and shows the out-of-memory screen instead of the disconnect screen (other/client-lifecycle-telemetry 8, other/gaps-8 statement 1, other/gaps-9 statement 1.8.3). */
@Test(groups = ["rendering"])
class OutOfMemoryRecoveryTest {

    fun `out of memory while joining recovers to the out-of-memory screen`() = client { client, context, guiRenderer ->
        recover(context, guiRenderer) { client.connect({ createPlaySession() }, starter = { throw OutOfMemoryError("joining") }) }
        assertNull(client.session)
        assertEquals(client.state, ClientStates.TITLE)
    }

    fun `queued main-thread tasks never run after the recovery`() = client { client, context, guiRenderer ->
        recover(context, guiRenderer) { client.connect({ createPlaySession() }, starter = { throw OutOfMemoryError("joining") }) }
        val ran = AtomicBoolean(false)
        context.queue += { ran.set(true) }
        awaitFrames(context, 4)
        assertFalse(ran.get())
    }

    fun `the recovery removes the overlay of a reload that can no longer finish`() = client { client, context, guiRenderer ->
        client.rendering.runOnRenderThread { guiRenderer.showReload(false, { false }) }
        recover(context, guiRenderer) { client.connect({ createPlaySession() }, starter = { throw OutOfMemoryError("joining") }) }
        assertNull(guiRenderer.overlay)
    }

    fun `out of memory while playing recovers to the out-of-memory screen`() = client { client, context, guiRenderer ->
        val playing = createPlaySession()
        client.connect({ playing }, starter = {})
        playing.state = PlaySessionStates.PLAYING
        awaitState(client, ClientStates.PLAYING)
        recover(context, guiRenderer) {
            playing.error = OutOfMemoryError("playing")
            playing.state = PlaySessionStates.ERROR
        }
        assertNull(client.session)
        assertNull(context.session)
        assertEquals(client.state, ClientStates.TITLE)
    }

    fun `out of memory while the atlases are built at the join recovers to the out-of-memory screen`() = client { client, context, guiRenderer ->
        val joining = createPlaySession()
        val exhausted = Exhausted().apply { armed = true }
        joining.assets.add(exhausted)
        recover(context, guiRenderer) { client.connect({ joining }, starter = { it.state = PlaySessionStates.PLAYING }) }
        assertTrue(exhausted.reads.get() > 0)
        assertNull(client.session)
        assertNull(context.session)
        assertNull(context.preparing)
        assertEquals(client.state, ClientStates.TITLE)
    }

    fun `out of memory while the atlases are built by a pack reload recovers to the out-of-memory screen`() = client { client, context, guiRenderer ->
        val exhausted = Exhausted()
        context.environment.assets.add(exhausted)
        val toasts = AtomicInteger()
        PackService.toast = { _, _ -> toasts.incrementAndGet() }
        recover(context, guiRenderer) {
            exhausted.armed = true
            PackService.reloads.reload()
        }
        assertTrue(exhausted.reads.get() > 0)
        assertEquals(toasts.get(), 0)
        assertNull(guiRenderer.overlay)
        assertEquals(client.state, ClientStates.TITLE)
    }

    /** Runs out of memory reading an atlas definition once [armed] */
    private class Exhausted : AssetsManager {
        @Volatile
        var armed = false
        val reads = AtomicInteger()
        override val loaded get() = true

        override fun getOrNull(path: ResourceLocation): InputStream? {
            if (!armed || !path.path.startsWith("atlases/")) return null
            reads.incrementAndGet()
            throw OutOfMemoryError("atlas")
        }

        override fun get(path: ResourceLocation) = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
    }

    /** A fresh client per case: after one recovery, a second out-of-memory error crashes. */
    private fun client(test: (Client, RenderContext, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            test(client, client.context, client.context.renderer[GUIRenderer]!!)
        } finally {
            ClientCrashes.enabled = false
            ClientCrashes.clear()
            client.stop()
        }
    }

    /** Runs [action] with the real client's crash handling on until the out-of-memory screen is the only screen. */
    private fun recover(context: RenderContext, guiRenderer: GUIRenderer, action: () -> Unit) {
        ClientCrashes.enabled = true
        try {
            action()
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while ((elementOrder(context, guiRenderer).firstOrNull() as? LayoutedGUIElement<*>)?.layout !is OutOfMemoryScreen) {
                check(!timeout.hasPassedNow()) { "Timed out waiting for the out-of-memory screen" }
                Thread.sleep(20)
            }
        } finally {
            ClientCrashes.enabled = false
        }
        awaitFrames(context, 4)
        val order = elementOrder(context, guiRenderer)
        assertTrue((order.firstOrNull() as? LayoutedGUIElement<*>)?.layout is OutOfMemoryScreen)
        assertEquals(order.size, 1)
    }

    // The recovered loop never runs queued tasks, so the order is copied under the GUI's order lock.
    private fun elementOrder(context: RenderContext, guiRenderer: GUIRenderer): List<GUIElement> {
        check(context.state.active) { "The render loop stopped" }
        return guiRenderer.gui.elementOrderSnapshot()
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private fun awaitState(client: Client, state: ClientStates) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (client.state != state) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $state, got ${client.state}" }
            Thread.sleep(20)
        }
    }
}
