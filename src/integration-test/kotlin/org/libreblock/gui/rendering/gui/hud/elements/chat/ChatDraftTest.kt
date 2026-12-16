/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.chat.ChatHistory
import org.libreblock.data.chat.message.ClientChatMessage
import org.libreblock.data.chat.message.SimpleChatMessage
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** ui/chat statements 24 and 28: a restored draft is drawn gray italic until the first edit, and a backspace before any edit clears it. */
@Test(groups = ["rendering"])
class ChatDraftTest {
    private lateinit var context: RenderContext
    private lateinit var chat: ChatElement

    private fun run(saveDrafts: Boolean, mode: ChatModes = ChatModes.EVERYTHING, test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        profiles.gui.chat.saveDrafts = saveDrafts
        profiles.gui.chat.chatMode = mode
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            context = client.context
            fire { chat = ChatElement(context.renderer[GUIRenderer]!!) }
            test()
        } finally {
            client.stop()
        }
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private val input get() = ChatElement::class.java.getDeclaredField("input").apply { isAccessible = true }.get(chat) as TextInputElement
    private val shown: ChatComponent get() = (TextInputElement::class.java.getDeclaredField("textElement").apply { isAccessible = true }.get(input) as TextElement).chatComponent

    private fun type(text: String) = fire { for (char in text) chat.onCharPress(char.code) }

    private fun escape() = fire {
        chat.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        chat.onClose()
    }

    private fun assertDraft(text: String) {
        assertEquals(input.value, text)
        assertTrue(input.draft)
        val component = shown as TextComponent
        assertEquals(component.message, text)
        assertEquals(component.color, ChatColors.GRAY)
        assertTrue(FormattingCodes.ITALIC in component.formatting)
    }

    private fun assertPlain(text: String) {
        assertEquals(input.value, text)
        assertFalse(input.draft)
        val component = shown as TextComponent
        assertEquals(component.message, text)
        assertNull(component.color)
        assertFalse(FormattingCodes.ITALIC in component.formatting)
    }

    fun `a restored draft is gray italic until the first edit`() = run(saveDrafts = true) {
        fire { chat.onOpen() }
        assertPlain("")
        type("hi")
        assertPlain("hi")
        escape()
        fire { chat.onOpen() }
        assertDraft("hi")
        fire { chat.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS) }
        assertDraft("hi")
        type("!")
        assertPlain("h!i")
        escape()

        fire { chat.onOpen() }
        assertDraft("h!i")
        fire { chat.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS) }
        assertPlain("")
        type("x")
        assertPlain("x")
        escape()

        fire { chat.onOpen() }
        assertDraft("x")
        escape()
        fire { chat.onOpen() }
        assertDraft("x")
        fire { chat.onClose() }
    }

    fun `a command draft is styled as a draft and escape without the option drops the draft`() = run(saveDrafts = false) {
        fire { chat.onOpen() }
        type("/say hi")
        fire { chat.onClose() }
        fire { chat.onOpen() }
        assertDraft("/say hi")
        escape()
        fire { chat.onOpen() }
        assertPlain("")
        fire { chat.onClose() }
    }

    /** Each layout, a resize included, puts the history position at the end. */
    fun `resizing the chat screen puts the history position at the end`() = run(saveDrafts = false) {
        val history = ChatElement::class.java.getDeclaredField("history").apply { isAccessible = true }.get(chat) as ChatHistory
        fire {
            history.add("a")
            history.add("b")
            chat.onOpen()
            chat.forceSilentApply()
            chat.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        }
        assertEquals(history.position, history.entries.size - 1)
        val renderer = context.renderer[GUIRenderer]!!
        fire {
            renderer.scaledSize = Vec2f(renderer.scaledSize.x + 2.0f, renderer.scaledSize.y)
            chat.forceSilentApply()
        }
        assertEquals(history.position, history.entries.size)
        fire { chat.onClose() }
    }

    /** ui/chat: with chat hidden, client system messages (feedback such as mute toggles or debug keys) are still logged, server messages are not. */
    fun `client system messages survive hidden chat`() = run(saveDrafts = false, mode = ChatModes.NOTHING) {
        @Suppress("UNCHECKED_CAST")
        val log = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(chat) as ChatLog<ChatComponent, *>
        assertEquals(log.visibility, ChatLog.Visibility.HIDDEN)
        val session = PlaySession::class.java.allocate()
        fire {
            chat.postInit()
            context.events.fire(ChatMessageEvent(session, SimpleChatMessage(TextComponent("server"), InternalChatMessage.TYPE)))
            context.events.fire(ChatMessageEvent(session, ClientChatMessage(TextComponent("client"), InternalChatMessage.TYPE)))
        }
        assertEquals(log.messages.map { it.message.message to it.source }, listOf("client" to ChatLog.Source.CLIENT_SYSTEM))
    }
}
