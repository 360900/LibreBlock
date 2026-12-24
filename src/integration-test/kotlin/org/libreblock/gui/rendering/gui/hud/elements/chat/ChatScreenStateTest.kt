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
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.chat.ChatHistory
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import org.testng.Assert.assertSame

/** Chat behind another screen, scroll resets and waking from the in-bed chat. */
@Test(groups = ["rendering"])
class ChatScreenStateTest {
    private lateinit var context: RenderContext
    private lateinit var gui: GUIRenderer

    private fun run(test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            context = client.context
            gui = context.renderer[GUIRenderer]!!
            val play = createSession().also { session = it }
            play::customChatCompletions.forceSet(CustomChatCompletions())
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            client.enterPlay(play)
            test()
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun openChat() = (gui.gui.elementOrder.single() as LayoutedGUIElement<*>).layout as ChatElement

    @Suppress("UNCHECKED_CAST")
    private fun log(chat: ChatElement) = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(chat) as ChatLog<ChatComponent, *>

    private fun confirm() = ChatConfirmScreen(gui, TextComponent("Title"), TextComponent("Message"), null, ChatConfirmScreen.LINK_BUTTON_WIDTH, listOf(TextComponent("OK") to {}))

    private fun fill(chat: ChatElement, count: Int = 40) {
        val log = log(chat)
        repeat(count) { log.add(TextComponent("line $it"), ChatLog.Source.CLIENT_SYSTEM, null, 0L) }
    }

    fun `a screen opened from chat leaves the chat background layer behind it`() = run {
        fire {
            ChatElement.open(gui, "")
            val chat = openChat()
            assertTrue(chat.skip)
            confirm().show()
            assertFalse(chat.skip)
            gui.gui.pop()
            assertTrue(chat.skip)
        }
    }

    fun `another screen replacing the chat resets its scroll`() = run {
        fire {
            ChatElement.open(gui, "")
            val chat = openChat()
            fill(chat)
            chat.onKey(KeyCodes.KEY_PAGE_UP, KeyChangeTypes.PRESS)
            val log = log(chat)
            assertTrue(log.scroll > 0)
            confirm().show()
            assertEquals(log.scroll, 0)
        }
    }

    fun `waking from the in-bed chat resets its scroll and keeps the typed text`() = run {
        fire {
            ChatElement.open(gui, "")
            val chat = openChat()
            fill(chat)
            chat.onKey(KeyCodes.KEY_PAGE_UP, KeyChangeTypes.PRESS)
            val log = log(chat)
            assertTrue(log.scroll > 0)
            chat.onCharPress('h'.code)
            val bed = ChatElement::class.java.getDeclaredField("bed").apply { isAccessible = true }
            bed.setBoolean(chat, true)
            chat.tick()
            assertEquals(log.scroll, 0)
            assertFalse(bed.getBoolean(chat))
            val input = ChatElement::class.java.getDeclaredField("input").apply { isAccessible = true }.get(chat) as TextInputElement
            assertEquals(input.value, "h")
            chat.onClose()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(chat: ChatElement, name: String) = ChatElement::class.java.getDeclaredField(name).apply { isAccessible = true }.get(chat) as T

    fun `escape in the in-bed chat does not drop the draft after waking`() = run {
        fire {
            ChatElement.open(gui, "")
            val chat = openChat()
            for (char in "hello") chat.onCharPress(char.code)
            ChatElement::class.java.getDeclaredField("bed").apply { isAccessible = true }.setBoolean(chat, true)
            chat.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
            chat.tick()
            assertTrue(openChat() === chat)
            gui.gui.clear()
            assertEquals(field<String?>(chat, "draft"), "hello")
        }
    }

    fun `waking from the in-bed chat puts the history position at the end`() = run {
        fire {
            ChatElement.open(gui, "")
            val chat = openChat()
            val history = field<ChatHistory>(chat, "history")
            history.add("a")
            history.layout()
            ChatElement::class.java.getDeclaredField("bed").apply { isAccessible = true }.setBoolean(chat, true)
            chat.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
            assertEquals(history.position, history.entries.size - 1)
            chat.tick()
            assertEquals(history.position, history.entries.size)
            gui.gui.clear()
        }
    }

    fun `resizing behind another screen puts the history position at the end`() = run {
        fire {
            ChatElement.open(gui, "")
            val chat = openChat()
            val history = field<ChatHistory>(chat, "history")
            history.add("a")
            history.layout()
            chat.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
            assertEquals(history.position, history.entries.size - 1)
            confirm().show()
            gui.scaledSize = Vec2f(gui.scaledSize.x + 2.0f, gui.scaledSize.y)
            gui.gui.onScreenChange()
            gui.gui.pop()
            assertTrue(openChat() === chat)
            assertEquals(history.position, history.entries.size)
            gui.gui.clear()
        }
    }

    fun `setting the delay to 0 releases queued messages at once unless paused`() = run {
        fire {
            val profile = context.environment.profiles.gui.chat
            val queue = context.session!!.chat.queue
            val paused = RenderContext::class.java.getDeclaredField("paused").apply { isAccessible = true }
            val shown = mutableListOf<String>()
            profile.delay = 2.0
            queue.add(2000L, null) { shown += "a"; true }
            queue.add(2000L, null) { shown += "b"; true }
            profile.delay = 1.0
            assertEquals(shown, emptyList<String>())
            paused.setBoolean(context, true)
            profile.delay = 0.0
            assertEquals(shown, emptyList<String>())
            paused.setBoolean(context, false)
            profile.delay = 2.0
            profile.delay = 0.0
            assertEquals(shown, listOf("a", "b"))
            assertEquals(queue.released, 0L)
        }
    }

    fun `the confirmation buttons are reached and pressed by keyboard`() = run {
        fire {
            val pressed = ArrayList<String>()
            ChatElement.open(gui, "")
            gui.widgetInput.setType(InputType.KEYBOARD_TAB)
            val screen = ChatConfirmScreen(gui, TextComponent("Title"), TextComponent("Message"), null, ChatConfirmScreen.LINK_BUTTON_WIDTH, listOf("Open", "Copy", "Cancel").map { TextComponent(it) to { pressed += it; Unit } })
            screen.show()
            assertEquals(screen.narratables().map { it.element }, screen.buttons)
            assertSame(screen.narratables().single { it.focused }.element, screen.buttons[0])
            screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
            screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
            assertEquals(pressed, listOf("Copy"))
            assertTrue(screen.buttons.all { it.size == Vec2f(ChatConfirmScreen.LINK_BUTTON_WIDTH, ChatConfirmScreen.BUTTON_HEIGHT) })
            val lefts = screen.buttons.map { screen.position(it)!!.x }
            assertEquals(lefts.zipWithNext { a, b -> b - a }, List(2) { ChatConfirmScreen.LINK_BUTTON_WIDTH + ChatConfirmScreen.BUTTON_GAP })
        }
    }
}
