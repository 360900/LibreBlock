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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.chat.ChatHistory
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** command/arguments rule 31, ui/screens statements 56 and 57 and ui/chat statement 27: when the chat screen shows its suggestion list. */
@Test(groups = ["rendering"])
class ChatSuggestionListTest {
    private lateinit var context: RenderContext

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        session.state = PlaySessionStates.LOADING
        return session
    }

    private fun awaitFrames(frames: Int = 2) {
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

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun Any.field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }.get(this)

    fun `the list is hidden at start and for history, shown by edits and Tab and hidden by Escape`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val play = createPlaySession().also { session = it }
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)
            awaitFrames()
            play.commandDispatcher = CommandDispatcher(CommandNode26.Root().apply {
                addChild(CommandNode26.Literal("help", executable = true))
                addChild(CommandNode26.Literal("here", executable = true))
            })

            val chat = gui.gui[ChatElement].layout
            val input = chat.field(ChatElement::class.java, "input") as NodeTextInputElement
            assertNull(input.background)
            val list = input.suggestions
            val history = chat.field(ChatElement::class.java, "history") as ChatHistory
            val open = ChatElement::class.java.getDeclaredMethod("open", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
            fun key(key: KeyCodes, type: KeyChangeTypes = KeyChangeTypes.PRESS): Boolean {
                var taken = false
                fire { taken = chat.onKey(key, type) }
                return taken
            }
            fun escape() {
                assertTrue(key(KeyCodes.KEY_ESCAPE))
                assertTrue(gui.gui.escapeTaken)
                gui.gui.escapeTaken = false
                key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE)
            }
            fun top() = (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout

            fire { history.entries += "/hel"; open.invoke(chat, true) }
            awaitFrames()
            assertEquals(input.value, "/")
            assertEquals(list.items.map { it.text }.sorted(), listOf("help", "here"))
            assertFalse(list.shown)

            fire { chat.onCharPress('h'.code) }
            assertEquals(input.value, "/h")
            assertTrue(list.shown)

            assertTrue(key(KeyCodes.KEY_HOME))
            assertEquals(input._pointer, 0)
            assertFalse(list.shown)
            assertTrue(key(KeyCodes.KEY_END))
            assertEquals(input._pointer, 2)
            assertTrue(list.shown)

            escape()
            assertFalse(list.shown)
            assertTrue(top() === chat)

            assertTrue(key(KeyCodes.KEY_TAB))
            assertTrue(list.shown)
            assertEquals(input.value, "/h")

            escape()
            fire { chat.onCharPress('e'.code) }
            assertEquals(input.value, "/he")
            assertTrue(list.shown)

            escape()
            key(KeyCodes.KEY_UP)
            assertEquals(input.value, "/hel")
            assertEquals(list.items.map { it.text }, listOf("help"))
            assertFalse(list.shown)

            profiles.gui.chat.autoSuggestions = false
            assertTrue(key(KeyCodes.KEY_TAB))
            assertTrue(list.shown)
            assertTrue(key(KeyCodes.KEY_TAB))
            assertEquals(input.value, "/help")
            assertTrue(list.shown)

            key(KeyCodes.KEY_BACKSPACE)
            assertEquals(input.value, "/hel")
            assertFalse(list.shown)
            assertTrue(key(KeyCodes.KEY_TAB))
            assertTrue(list.shown)
            profiles.gui.chat.autoSuggestions = true

            fire { gui.gui.pop() }
            assertFalse(top() === chat)
            fire { ChatElement.open(gui, "/he") }
            awaitFrames()
            assertEquals(input.value, "/he")
            assertEquals(list.items.map { it.text }.sorted(), listOf("help", "here"))
            assertFalse(list.shown)
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }
}
