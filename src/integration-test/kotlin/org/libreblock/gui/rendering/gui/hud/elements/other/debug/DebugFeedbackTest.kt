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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.chat.message.SimpleChatMessage
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.input.key.DebugKeyBindings.debugVersion
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.annotations.Test

/** Debug key feedback of spec ui/controls statement 60 and ui/debug-overlay, Behavior 6.4 and 6.5. */
@Test(groups = ["protocol"])
class DebugFeedbackTest {

    fun `F3+V prints the header and the version lines in chat`() {
        val session = session()
        session.language = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
                val format = mapOf("debug.prefix" to "[Debug]:", "debug.version.header" to "Version info:")[key?.path] ?: return null
                return PlaceholderUtil.format(format, parent, restricted, *data)
            }
        }
        val shown = mutableListOf<ChatMessage>()
        session.events.listen<ChatMessageEvent> { shown += it.message }

        session.debugVersion(listOf("LibreBlock 26.4 (protocol 778)", "second line"))

        assertEquals(shown.map { it.text.message }, listOf("[Debug]: Version info:", "LibreBlock 26.4 (protocol 778)", "second line"))
        for (message in shown) {
            assertFalse(message is InternalChatMessage, message.text.message)
            assertEquals((message as SimpleChatMessage).type.identifier, DefaultMessageTypes.CHAT)
        }
    }
}
