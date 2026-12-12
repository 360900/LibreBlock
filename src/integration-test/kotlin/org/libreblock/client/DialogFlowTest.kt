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

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogAfterAction
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogHolder
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogActions
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class DialogFlowTest {

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    private fun awaitFrames(context: RenderContext, frames: Int = 2) {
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

    private fun kinds(guiRenderer: GUIRenderer) = guiRenderer.gui.screens.map {
        when (it) {
            is DialogScreen -> "D:" + it.dialog.title.message
            is WaitingScreen -> "S"
            is DialogConfirmScreen -> if (it.warning) "W" else "C"
            else -> it::class.simpleName
        }
    }

    private fun notice(title: String, after: String = "close", escape: Boolean = true) = mapOf("type" to "minecraft:notice", "title" to title, "after_action" to after, "pause" to 0.toByte(), "can_close_with_escape" to (if (escape) 1 else 0).toByte())

    fun `dialogs open, replace, clear and wait`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val play = createPlaySession().also { session = it }
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames(context)
            val network = play.connection as TestNetwork
            while (network.take() != null) Unit
            fun run(action: () -> Unit) {
                client.openScreen { action() }
                awaitFrames(context)
            }
            fun dialog(title: String, after: String = "close", escape: Boolean = true) = DialogCodec.decode(notice(title, after, escape), play.registries)
            fun top() = guiRenderer.gui.screens.first() as DialogScreen

            run { DialogScreens.open(guiRenderer, dialog("a")) }
            assertEquals(kinds(guiRenderer), listOf("D:a"))
            run { DialogScreens.open(guiRenderer, dialog("b")) }
            assertEquals(kinds(guiRenderer), listOf("D:b"))

            run { DialogScreens.warn(guiRenderer) }
            assertEquals(kinds(guiRenderer), listOf("W", "D:b"))
            run { DialogScreens.open(guiRenderer, dialog("c")) }
            assertEquals(kinds(guiRenderer), listOf("W", "D:c"))
            run { DialogScreens.clear(guiRenderer) }
            assertEquals(kinds(guiRenderer), listOf("W"))
            run { guiRenderer.gui.pop() }
            assertEquals(kinds(guiRenderer), emptyList<String>())

            run { DialogScreens.open(guiRenderer, dialog("wait", after = "wait_for_response")) }
            run { DialogActions.run(top(), DialogAction.Custom(ResourceLocation.of("a:b"), null), top().dialog.afterAction) }
            assertEquals(kinds(guiRenderer), listOf("S"))
            assertEquals((network.take() as CustomClickActionC2SP).id, ResourceLocation.of("a:b"))
            run { DialogScreens.clear(guiRenderer) }
            assertEquals(kinds(guiRenderer), listOf("S"))
            run { DialogScreens.open(guiRenderer, dialog("after")) }
            assertEquals(kinds(guiRenderer), listOf("D:after"))

            run { DialogActions.run(top(), null, DialogAfterAction.NONE) }
            assertEquals(kinds(guiRenderer), listOf("D:after"))
            run { top().onEscape() }
            assertEquals(kinds(guiRenderer), emptyList<String>())

            run { DialogScreens.open(guiRenderer, dialog("stay", escape = false)) }
            run { top().onEscape() }
            assertEquals(kinds(guiRenderer), listOf("D:stay"))
            run { DialogActions.run(top(), DialogAction.ShowDialog(DialogHolder.Inline(dialog("next"))), DialogAfterAction.CLOSE) }
            assertEquals(kinds(guiRenderer), listOf("D:next"))
            run { DialogScreens.clear(guiRenderer) }
            assertNull(guiRenderer.gui.screens.firstOrNull())
            assertTrue(network.take() == null)
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }
}
