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
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.commands.arguments.BrigadierReader
import org.libreblock.commands.arguments.CommandArgumentType
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.commands.arguments.CommandParseContext
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.commands.arguments.MessageArgumentType
import org.libreblock.commands.arguments.WordArgumentType
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.chat.signature.SecureChat
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.SendMessageClickEvent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.SignChatScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.chat.SignedChatMessageC2SP
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** A clicked run_command from the chat screen that requires a signature confirms with chat.copy, never suggest_command. */
@Test(groups = ["rendering"], singleThreaded = true)
class ChatCommandConfirmationTest {
    private class Recorder : SystemAPI {
        val calls = mutableListOf<String>()
        override fun openURL(url: String) { calls += "url $url" }
        override fun openFile(file: File) { calls += "file ${file.path}" }
        override fun getClipboard(): String? = null
        override fun setClipboard(data: String) { calls += "clipboard $data" }
    }

    private lateinit var context: RenderContext

    private fun awaitFrames(frames: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> top(gui: GUIRenderer) = (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T

    private fun withPlay(test: (gui: GUIRenderer, play: PlaySession, sent: () -> List<C2SPacket>, recorder: Recorder) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val previous = SystemUtil.api
        val recorder = Recorder()
        SystemUtil.api = recorder
        val profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            context = client.context
            val gui = context.renderer[GUIRenderer]!!
            val play = createSession().also { session = it }
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            play.state = PlaySessionStates.LOADING
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (client.state != ClientStates.PLAYING) {
                check(!timeout.hasPassedNow()) { "Timed out waiting for PLAYING, got ${client.state}" }
                Thread.sleep(20)
            }
            awaitFrames()
            play.commandDispatcher = CommandDispatcher(CommandNode26.Root().apply {
                addChild(CommandNode26.Literal("say").addChild(CommandNode26.Argument("message", MessageArgumentType, executable = true)))
            })
            val network = play.connection as TestNetwork
            client.asActive { test(gui, play, { generateSequence { network.take() }.toList() }, recorder) }
        } finally {
            SystemUtil.api = previous
            client.stop()
            session?.assets?.unload()
        }
    }

    fun `signature required run command from chat copies the command instead of suggesting it`() = withPlay { gui, play, sent, recorder ->
        fire { ChatElement.open(gui, "") }
        awaitFrames()
        val chat = top<ChatElement>(gui) ?: error("the chat screen is open")
        sent()

        val click = ChatElement::class.java.getDeclaredMethod("click", ClickEvent::class.java).apply { isAccessible = true }
        fire { click.invoke(chat, SendMessageClickEvent("/say hi")) }
        awaitFrames()

        val confirm = top<ChatConfirmScreen>(gui) ?: error("the confirmation screen is open")
        val labels = listOf("chat.copy", "gui.back").map { play.language.forceTranslate(minecraft(it)).message }
        assertEquals(confirm.buttons.map { it.textElement.chatComponent.message }, labels)

        fire { confirm.buttons[0].submit() }
        awaitFrames()
        assertEquals(recorder.calls, listOf("clipboard /say hi"))
        assertTrue(sent().none { it is CommandC2SP }, "copying must not send the command")
        assertTrue(top<ChatElement>(gui) != null, "the accept action returns to the chat screen")
    }

    fun `signature required run command without a screen uses the confirm layout and inserts the command into command chat`() = withPlay { gui, play, sent, _ ->
        val chat = gui.gui[ChatElement].layout
        chat.javaClass.getDeclaredField("draft").apply { isAccessible = true }.set(chat, "/me ")
        fire { SendMessageClickEvent.run(gui, "/say hi") }
        awaitFrames()

        val confirm = top<ChatConfirmScreen>(gui) ?: error("the confirmation screen is open")
        val labels = listOf("multiplayer.confirm_command.suggest_command", "gui.cancel").map { play.language.forceTranslate(minecraft(it)).message }
        assertEquals(confirm.buttons.map { it.textElement.chatComponent.message }, labels)
        assertTrue(confirm.buttons.all { it.size.x == ChatConfirmScreen.COMMAND_BUTTON_WIDTH })

        fire { confirm.buttons[0].submit() }
        awaitFrames()
        assertTrue(top<ChatElement>(gui) === chat, "the accept action opens the chat screen")
        assertEquals((chat.javaClass.getDeclaredField("input").apply { isAccessible = true }.get(chat) as NodeTextInputElement).value, "/me say hi")
        assertTrue(sent().none { it is CommandC2SP }, "suggesting must not send the command")
    }

    fun `sending where signed chat is required closes the chat and asks whether to sign`() = withPlay { gui, play, sent, _ ->
        play::util.forceSet(SessionUtil(play))
        PlaySession::class.java.getDeclaredField("customChatCompletions").apply { isAccessible = true }.set(play, CustomChatCompletions())
        val secure = SecureChat(play, { SignChatScreen.open(play.secureChat::choose) }, {})
        SecureChat::class.java.getDeclaredField("enforce").apply { isAccessible = true }.setBoolean(secure, true)
        play::secureChat.forceSet(secure)
        fire { ChatElement.open(gui, "hello") }
        awaitFrames()
        val chat = top<ChatElement>(gui) ?: error("the chat screen is open")
        sent()

        fire { chat.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        awaitFrames(4)
        assertTrue(top<SignChatScreen>(gui) != null, "the signing prompt is open")
        assertEquals(gui.gui.elementOrder.size, 1, "the chat is closed")
        assertTrue(sent().none { it is SignedChatMessageC2SP }, "the message is held")

        fire { gui.gui.popOrPause() }
        awaitFrames()
        assertTrue(gui.gui.elementOrder.isEmpty())
    }

    fun `suggesting into a chat covered by another screen replaces its input with the command`() = withPlay { gui, _, sent, _ ->
        val input = { chat: ChatElement -> (chat.javaClass.getDeclaredField("input").apply { isAccessible = true }.get(chat) as NodeTextInputElement).value }

        fire { ChatElement.open(gui, "/me hello") }
        awaitFrames()
        val chat = top<ChatElement>(gui) ?: error("the chat screen is open")
        val click = ChatElement::class.java.getDeclaredMethod("click", ClickEvent::class.java).apply { isAccessible = true }
        fire { click.invoke(chat, SendMessageClickEvent("/say hi")) }
        awaitFrames()
        assertTrue(top<ChatConfirmScreen>(gui) != null, "the confirmation screen covers the chat")
        assertEquals(input(chat), "/me hello")

        fire { ChatElement.suggest(gui, "say hi") }
        awaitFrames()
        assertTrue(top<ChatElement>(gui) === chat, "the chat screen is open again")
        assertEquals(gui.gui.elementOrder.size, 1)
        assertEquals(input(chat), "/say hi")

        fire { ChatElement.open(gui, "/me hello") }
        fire { gui.gui.clear(preserveChat = true) }
        fire { SendMessageClickEvent.run(gui, "/say hi") }
        awaitFrames()
        val confirm = top<ChatConfirmScreen>(gui) ?: error("the confirmation screen is open over the kept chat")
        fire { confirm.buttons[0].submit() }
        awaitFrames()
        assertTrue(top<ChatElement>(gui) === chat, "the accept action opens the chat screen")
        assertEquals(input(chat), "/say hi")
        assertTrue(sent().none { it is CommandC2SP }, "suggesting must not send the command")
    }

    private fun say(type: CommandArgumentType<*>) = CommandDispatcher(CommandNode26.Root().apply {
        addChild(CommandNode26.Literal("say").addChild(CommandNode26.Argument("message", type, executable = true)))
    })

    /** Types [text] into a new chat with Commands Only and [typed] as command tree, then presses Enter with [entered]; returns the sent commands. */
    private fun enter(gui: GUIRenderer, play: PlaySession, sent: () -> List<C2SPacket>, text: String, typed: CommandDispatcher, entered: CommandDispatcher = typed, before: () -> Unit = {}): List<String> {
        val mode = play.profiles.gui.chat.chatMode
        try {
            play.profiles.gui.chat.chatMode = ChatModes.COMMANDS_ONLY
            play::util.forceSet(SessionUtil(play))
            play.commandDispatcher = typed
            fire { ChatElement.open(gui, "") }
            awaitFrames()
            val chat = top<ChatElement>(gui) ?: error("the chat screen is open")
            for (char in text) fire { chat.onCharPress(char.code) }
            awaitFrames()
            sent()
            play.commandDispatcher = entered
            before()
            fire { chat.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
            awaitFrames()
            fire { if (top<ChatElement>(gui) === chat) gui.gui.pop() }
            return sent().filterIsInstance<CommandC2SP>().map { it.command }
        } finally {
            play.profiles.gui.chat.chatMode = mode
        }
    }

    fun `commands only enter reuses the parse of the typed text`() = withPlay { gui, play, sent, _ ->
        val parses = AtomicInteger()
        val counting = object : CommandArgumentType<String> by WordArgumentType {
            override fun parse(reader: BrigadierReader, context: CommandParseContext) = WordArgumentType.parse(reader, context).also { parses.incrementAndGet() }
        }
        var typed = 0
        assertEquals(enter(gui, play, sent, "/say hi", say(counting)) { typed = parses.get() }, listOf("say hi"))
        assertTrue(typed > 0)
        assertEquals(parses.get(), typed)
    }

    fun `commands only enter follows a command tree received after typing`() = withPlay { gui, play, sent, _ ->
        assertEquals(enter(gui, play, sent, "/say hi", say(MessageArgumentType), say(WordArgumentType)), listOf("say hi"))
        assertEquals(enter(gui, play, sent, "/say hi", say(WordArgumentType), say(MessageArgumentType)), emptyList<String>())
    }
}
