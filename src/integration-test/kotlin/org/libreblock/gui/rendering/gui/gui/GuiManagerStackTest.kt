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

package org.libreblock.gui.rendering.gui.gui

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class GuiManagerStackTest {

    fun `title is the root screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            val title = gui.elementOrder.single()

            assertEquals(client.state, ClientStates.TITLE)
            assertTrue((title as LayoutedGUIElement<*>).layout is TitleScreen)

            runOnRenderThread(client.context) { gui.popOrPause() }
            assertEquals(gui.elementOrder.single(), title)

            runOnRenderThread(client.context) { gui.pause() }
            assertEquals(gui.elementOrder.single(), title)

            val session = createPlaySession()
            client.enterPlay(session)
            assertEquals(client.state, ClientStates.PLAYING)
            assertNull(gui.elementOrder.singleOrNull())

            runOnRenderThread(client.context) { gui.pause() }
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is PauseMenu)

            client.leavePlay()
            assertEquals(client.state, ClientStates.TITLE)
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is TitleScreen)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 10_000)
    fun `atlas reload rebuilds the title`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            val atlas = renderer.atlas

            runOnRenderThread(client.context) {
                renderer.unload()
                renderer.reloadAtlas()
                gui.open(TitleScreen)
            }

            assertNotSame(renderer.atlas, atlas)
            assertEquals(gui.elementOrder.size, 1)
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is TitleScreen)
        } finally {
            client.stop()
        }
    }

    fun `environment switch waits for play to end`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val replacement = ClientAssets.createIntegrated(client.profiles)
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())

            client.applyEnvironment(replacement)
            assertNotSame(client.environment, replacement)

            client.leavePlay()
            assertSame(client.environment, replacement)
        } finally {
            replacement.assets.unload()
            client.stop()
        }
    }

    @Test(timeOut = 10_000)
    fun `transient screens unload when replaced`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui

            runOnRenderThread(client.context) {
                gui.push(TestScreen(renderer))
                val element = gui.elementOrder.first() as LayoutedGUIElement<*>
                element.prepareAsync()
                element.postPrepare()
                assertNotNull(element.mesh)

                gui.open(TitleScreen)
                assertNull(element.mesh)

                element.prepareAsync()
                assertNull(element.mesh)
            }
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `a screen opened from play already has the released pointer`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val renderer = client.context.renderer[GUIRenderer]!!
            val screen = TestScreen(renderer)
            runOnRenderThread(client.context) { renderer.gui.rearrange { it += renderer.gui.layout(screen) } }
            assertSame(screen.handlerOnOpen, renderer)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `entering play while dead opens the death screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            session.player.healthCondition = HealthCondition(hp = 0.0f)
            client.enterPlay(session)
            val gui = client.context.renderer[GUIRenderer]!!.gui

            val death = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout
            assertTrue(death is RespawnMenu)
            assertNull((death as RespawnMenu).cause)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `closing the last screen while dead opens the death screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            session.player.healthCondition = HealthCondition(hp = 0.0f)
            client.enterPlay(session)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            runOnRenderThread(client.context) { gui.clear() }
            assertNull(gui.elementOrder.singleOrNull())

            runOnRenderThread(client.context) { gui.pause() }
            runOnRenderThread(client.context) { gui.pop() }

            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is RespawnMenu)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `closing the last screen alive leaves no screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val gui = client.context.renderer[GUIRenderer]!!.gui

            runOnRenderThread(client.context) { gui.pause() }
            runOnRenderThread(client.context) { gui.pop() }

            assertNull(gui.elementOrder.singleOrNull())
        } finally {
            client.stop()
        }
    }

    private class TestScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer) {
        var handlerOnOpen: Any? = null

        init {
            this += ButtonElement(guiRenderer, "Test") {}
        }

        override fun onOpen() {
            handlerOnOpen = context.input.handler.handler
            super.onOpen()
        }
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        return session
    }

    private fun runOnRenderThread(context: RenderContext, action: () -> Unit) {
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
}
