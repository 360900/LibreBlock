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

package org.libreblock.data.chat

import org.libreblock.commands.arguments.SessionCommandContexts
import org.libreblock.data.accounts.AccountAccess
import org.libreblock.data.accounts.AccountProperties
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** LibreBlock decision: chat is never restricted by account properties or profile flags, only by the player's own chat option. */
@Test(groups = ["chat"])
class RestrictedAccountChatTest {

    fun `an account with chat restrictions still has chat enabled`() {
        val reply = mapOf(
            "privileges" to mapOf("onlineChat" to mapOf("enabled" to false), "multiplayerServer" to mapOf("enabled" to true)),
            "profanityFilterPreferences" to mapOf("profanityFilterOn" to true),
        )
        val access = AccountAccess({ AccountProperties.of(reply) }, { setOf("CHAT_RESTRICTED") }, { it.run() })
        access.await()
        assertEquals(access.current, AccountProperties(serversAllowed = true))
        assertNull(access.tooltip(false))

        val session = createSession()
        assertEquals(session.profiles.gui.chat.chatMode, ChatModes.EVERYTHING)
        val context = SessionCommandContexts.create(session)
        assertTrue(context.canSendMessages())
        assertTrue(context.canSendCommands())
    }
}
