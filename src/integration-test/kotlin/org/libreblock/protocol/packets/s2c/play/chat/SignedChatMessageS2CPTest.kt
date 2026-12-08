/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play.chat

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.uuid.UUIDUtil.toUUID
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.sender.UnknownMessageSender
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.PacketReadingTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["packet"])
class SignedChatMessageS2CPTest {

    private fun session(version: String): PlaySession {
        val session = createSession(version = version)
        session::language.forceSet(LanguageManager())
        session::tabList.forceSet(TabList())
        session.registries.messageType[0] = ChatMessageType(minecraft("dummy"), TypeProperties("test", emptyList(), emptyMap()), null, ChatTextPositions.CHAT)

        return session
    }

    fun vanilla_23w40a() {
        val packet = PacketReadingTestUtil.read("signed_chat_message/vanilla_23w40a", "23w40a", session("23w40a"), constructor = ::SignedChatMessageS2CP)
        assertEquals(packet.message.message, "abc")
        assertEquals(packet.message.sender, UnknownMessageSender("a21a6c65-bbd4-48ca-9d79-e07139e1780d".toUUID()))
    }

    fun `vanilla 1_20_4`() {
        val packet = PacketReadingTestUtil.read("signed_chat_message/vanilla_1_20_4", "1.20.4", session("1.20.4"), constructor = ::SignedChatMessageS2CP)
        assertEquals(packet.message.message, "very signed message")
        assertEquals(packet.message.sender, UnknownMessageSender("24f0d4a2-1787-4761-aeef-39c90824e746".toUUID()))
    }
}

