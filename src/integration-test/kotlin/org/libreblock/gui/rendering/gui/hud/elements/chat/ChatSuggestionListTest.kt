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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.commands.arguments.CustomSuggestionSpec
import org.libreblock.commands.arguments.ServerSuggestionManager
import org.libreblock.commands.arguments.SuggestionItem
import org.libreblock.commands.arguments.WordArgumentType
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.chat.ChatHistory
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ChatSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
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

/** When the chat screen shows its suggestion list and its usage hints. */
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

    /** Starts a client in a world with [root] as command tree and runs [test] on its chat. */
    private fun withChat(root: CommandNode26.Root, test: (gui: GUIRenderer, play: PlaySession, profiles: SelectedProfiles) -> Unit) {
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
            play.commandDispatcher = CommandDispatcher(root)
            test(gui, play, profiles)
        } finally {
            profiles.gui.chat.autoSuggestions = true
            client.stop()
            session?.assets?.unload()
        }
    }

    private fun GUIRenderer.chat() = gui[ChatElement].layout

    private fun GUIRenderer.key(key: KeyCodes, type: KeyChangeTypes = KeyChangeTypes.PRESS): Boolean {
        var taken = false
        fire { taken = chat().onKey(key, type) }
        return taken
    }

    private fun GUIRenderer.escape() {
        assertTrue(key(KeyCodes.KEY_ESCAPE))
        assertTrue(gui.escapeTaken)
        gui.escapeTaken = false
        key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE)
    }

    private fun GUIRenderer.type(text: String) {
        for (char in text) fire { chat().onCharPress(char.code) }
    }

    /** The widths of the usage line boxes [input] draws below the chat input, from the bottom line up. */
    private fun GUIRenderer.drawnUsage(input: NodeTextInputElement): List<Int> {
        val recording = RecordingGuiConsumer()
        var height = 0
        fire {
            val canvas = HudCanvas(this, Vec2f.EMPTY, recording, null)
            height = canvas.height
            input.renderSuggestions(canvas, 0)
        }
        val boxes = recording.quads.filter { it.end.y - it.start.y == ChatSpec.ROW_HEIGHT.toFloat() }
        return List(boxes.size) { index -> boxes.single { it.start.y == ChatSpec.usageY(height, index).toFloat() } }.map { (it.end.x - it.start.x).toInt() }
    }

    fun `the list is hidden at start and for history, shown by edits and Tab and hidden by Escape`() = withChat(CommandNode26.Root().apply {
        addChild(CommandNode26.Literal("help", executable = true))
        addChild(CommandNode26.Literal("here", executable = true))
    }) { gui, _, profiles ->
        val chat = gui.gui[ChatElement].layout
        val input = chat.field(ChatElement::class.java, "input") as NodeTextInputElement
        assertNull(input.background)
        val list = input.suggestions
        val history = chat.field(ChatElement::class.java, "history") as ChatHistory
        val open = ChatElement::class.java.getDeclaredMethod("open", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        fun key(key: KeyCodes) = gui.key(key)
        fun escape() = gui.escape()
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
        key(KeyCodes.KEY_DOWN)
        assertEquals(input.value, "/he")
        assertTrue(list.shown)
        escape()
        key(KeyCodes.KEY_UP)
        assertEquals(input.value, "/hel")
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
    }

    /** The first pointer event after opening enters the chat, it may already be on a row. */
    fun `a pointer entering the chat on a row selects it`() = withChat(CommandNode26.Root().apply {
        addChild(CommandNode26.Literal("help", executable = true))
        addChild(CommandNode26.Literal("here", executable = true))
    }) { gui, _, _ ->
        val chat = gui.chat()
        val input = chat.field(ChatElement::class.java, "input") as NodeTextInputElement
        fire { ChatElement.open(gui, "/") }
        awaitFrames()
        gui.type("he")
        assertTrue(input.suggestions.shown)
        assertEquals(input.suggestions.selected, 0)

        val list = input.list(4)!!
        val position = Vec2f(list.left + 4.0f, list.top + ChatSpec.ROW_HEIGHT * 1.5f)
        fire { chat.onMouseLeave(); chat.onMouseEnter(position, position) }
        assertEquals(input.suggestions.selected, 1)
    }

    /** A server reply for text the input no longer shows is dropped, here after a dot command took the input without a command update. */
    fun `a late server reply leaves a dot command typed meanwhile alone`() = withChat(CommandNode26.Root().apply {
        addChild(CommandNode26.Literal("give").apply {
            addChild(CommandNode26.Literal("all", executable = true))
            addChild(CommandNode26.Argument("who", WordArgumentType, executable = true, customSuggestion = CustomSuggestionSpec.AskServer))
        })
    }) { gui, play, _ ->
        val input = gui.chat().field(ChatElement::class.java, "input") as NodeTextInputElement
        play::serverSuggestions.forceSet(ServerSuggestionManager { _, _ -> })
        fire { ChatElement.open(gui, "/give ") }
        awaitFrames()
        assertEquals(input.value, "/give ")
        val pending = play.serverSuggestions.currentId
        assertTrue(pending >= 0)
        assertEquals(input.suggestions.items.map { it.text }, listOf("all"))

        fire { input.value = ".he" }
        val local = input.suggestions.items.map { it.text }
        assertTrue(play.serverSuggestions.onResponse(pending, 6, 0, listOf(SuggestionItem(6, 6, "Bob"))))
        awaitFrames()
        assertEquals(input.value, ".he")
        assertEquals(input.suggestions.items.map { it.text }, local)
        assertFalse("Bob" in local)
    }

    /** Hidden suggestions take the place of the usage and parse hints, but not of the line saying chat messages are not allowed. */
    fun `hidden suggestions hide the usage hints but keep the not allowed line`() = withChat(CommandNode26.Root().apply {
        addChild(CommandNode26.Literal("give").apply {
            addChild(CommandNode26.Literal("all", executable = true))
            addChild(CommandNode26.Argument("who", WordArgumentType, executable = true))
        })
    }) { gui, play, profiles ->
        val chat = gui.chat()
        val input = chat.field(ChatElement::class.java, "input") as NodeTextInputElement
        val open = ChatElement::class.java.getDeclaredMethod("open", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        fun usage() = gui.drawnUsage(input)
        fun hints() = (input.field(NodeTextInputElement::class.java, "usage") as List<*>).size

        fire { open.invoke(chat, true) }
        awaitFrames()
        gui.type("give ")
        assertEquals(input.value, "/give ")
        assertEquals(input.suggestions.items.map { it.text }, listOf("all"))
        assertTrue(input.suggestions.shown)
        assertTrue(hints() > 0)

        gui.escape()
        assertFalse(input.suggestions.shown)
        assertEquals(usage(), emptyList<Int>())

        gui.key(KeyCodes.KEY_BACKSPACE)
        profiles.gui.chat.autoSuggestions = false
        gui.type(" ")
        assertEquals(input.value, "/give ")
        assertFalse(input.suggestions.shown)
        assertEquals(input.suggestions.items.map { it.text }, listOf("all"))
        assertTrue(hints() > 0)
        assertEquals(usage(), emptyList<Int>())

        gui.type("x")
        assertTrue(input.suggestions.items.isEmpty())
        assertTrue(usage().isNotEmpty())
        profiles.gui.chat.autoSuggestions = true

        val mode = play.profiles.gui.chat.chatMode
        try {
            play.profiles.gui.chat.chatMode = ChatModes.COMMANDS_ONLY
            play::customChatCompletions.forceSet(CustomChatCompletions().apply { set(listOf("hello")) })
            fire { gui.gui.pop() }
            fire { ChatElement.open(gui, "") }
            awaitFrames()
            gui.type("he")
            assertEquals(input.value, "he")
            assertEquals(input.suggestions.items.map { it.text }, listOf("hello"))
            assertFalse(input.suggestions.shown)
            val key = minecraft("chat_screen.messages_not_allowed")
            val notAllowed = play.languageOrNull?.forceTranslate(key) ?: LanguageUtil.getFallbackTranslation(key, null, false)
            val (x0, x1) = ChatSpec.usageBox(0, HudCanvas.width(gui, notAllowed))
            assertEquals(usage(), listOf(x1 - x0))
        } finally {
            play.profiles.gui.chat.chatMode = mode
        }
    }
}
