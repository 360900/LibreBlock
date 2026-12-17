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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.chat.ChatMessageS2CP
import org.libreblock.protocol.packets.s2c.play.chat.SignedChatMessageS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Chat muting of ui/social-accessibility 1.9 through the social muted set. */
@Test(groups = ["protocol"])
class SocialChatFilterTest {

    fun `muted sender's player chat is dropped and shown senders are recorded`() {
        val session = session()
        session.registries.messageType.add(1, ChatMessageType(minecraft("say"), TypeProperties("chat.type.text", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap()), null, ChatTextPositions.CHAT))
        val sender = UUID(0L, 7L)
        session.tabList.uuid[sender] = PlayerAdditional("Bob")
        var fired = 0
        session.events.listen<ChatMessageEvent> { fired++ }
        val hex = "00 ${repeat("00", 15)} 07 00 00 01 61 ${repeat("00", 8)} ${repeat("00", 8)} 00 00 00 02 ${text("Bob")} 00"

        read(session, hex, ::SignedChatMessageS2CP).handle(session)
        assertEquals(fired, 1)
        assertEquals(session.social.messageSenders(), listOf(Pair(sender, "Bob")))

        session.social.manager.muted += sender
        read(session, hex.replaceFirst("00", "01"), ::SignedChatMessageS2CP).handle(session)
        assertEquals(fired, 1)
        assertEquals(session.social.messageSenders().size, 1)
    }

    fun `system chat naming a muted player is dropped`() {
        val session = session()
        var fired = 0
        session.events.listen<ChatMessageEvent> { fired++ }
        val alice = UUID(0L, 9L)
        session.tabList.seen["Alice"] = alice
        val hex = "77 ${text("§a<Alice> hello")} 00"

        readVector(session, hex, ::ChatMessageS2CP).handle(session)
        assertEquals(fired, 1)

        session.social.manager.muted += alice
        assertTrue(session.chat.blocked(alice))
        readVector(session, hex, ::ChatMessageS2CP).handle(session)
        assertEquals(fired, 1)

        session.profiles.gui.chat.hideMatchedNames = false
        readVector(session, hex, ::ChatMessageS2CP).handle(session)
        assertEquals(fired, 2)
        session.profiles.gui.chat.hideMatchedNames = true
    }

    fun `account blocked system chat is dropped only in online mode`() {
        val session = session()
        var fired = 0
        session.events.listen<ChatMessageEvent> { fired++ }
        val alice = UUID(0L, 9L)
        session.tabList.seen["Alice"] = alice
        session.social.manager.accountBlocked = { it == alice }
        val hex = "77 ${text("<Alice> hello")} 00"

        readVector(session, hex, ::ChatMessageS2CP).handle(session)
        assertEquals(fired, 1)
        session.onlineMode = true
        readVector(session, hex, ::ChatMessageS2CP).handle(session)
        assertEquals(fired, 1)
        assertEquals(0, session.social.manager.muted.size)
    }
}
