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

package org.libreblock.client.server

import org.libreblock.assets.pack.server.ServerPackStatus
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.dialog.DialogType
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.CodeOfConductScreen
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.SessionTestUtil.coreDialogs
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.configuration.AcceptCodeOfConductC2SP
import org.libreblock.protocol.packets.s2c.common.ServerLinksS2CP
import org.libreblock.protocol.packets.s2c.login.EncryptionS2CP
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIError
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.io.IOException

@Test(groups = ["network"])
class MultiplayerSessionTest {

    private fun PlaySession.sent(): List<C2SPacket> = generateSequence { (connection as TestNetwork).take() }.toList()

    fun `stored code of conduct hash accepts at once`() {
        val session = createSession()
        session.server = ServerData("A", "a").apply { acceptedCodeOfConduct = ServerData.codeOfConductHash("abc") }
        assertTrue(CodeOfConductScreen.accept(session, "abc"))
        assertTrue(session.sent().single() is AcceptCodeOfConductC2SP)
        expectThrows(IllegalStateException::class.java) { CodeOfConductScreen.accept(session, "abc") }
    }

    fun `changed or unknown code of conduct prompts`() {
        val session = createSession()
        session.server = ServerData("A", "a").apply { acceptedCodeOfConduct = ServerData.codeOfConductHash("abc") }
        assertFalse(CodeOfConductScreen.accept(session, "abd"))
        assertTrue(session.sent().isEmpty())

        val local = createSession()
        assertFalse(CodeOfConductScreen.accept(local, ""))
    }

    fun `empty code of conduct matches a fresh entry`() {
        val session = createSession()
        session.server = ServerData("A", "a")
        assertTrue(CodeOfConductScreen.accept(session, ""))
    }

    fun `resource pack policy is the server pack status`() {
        assertEquals(ServerPackStatus.of(ServerData.ResourcePackPolicy.ENABLED.accept), ServerPackStatus.ENABLED)
        assertEquals(ServerPackStatus.of(ServerData.ResourcePackPolicy.DISABLED.accept), ServerPackStatus.DISABLED)
        assertEquals(ServerPackStatus.of(ServerData.ResourcePackPolicy.PROMPT.accept), ServerPackStatus.PROMPT)
        for (status in ServerPackStatus.entries) assertEquals(ServerPackStatus.of(ServerData.ResourcePackPolicy.of(status.accept).accept), status)
    }

    fun `server links keep only web links`() {
        val links = listOf(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(6), "ftp://a.example"), ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "HTTPS://b.example"), ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(2), "bad uri"), ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(3), "javascript:alert(1)"))
        val valid = links.mapNotNull { ServerLink.of(it) }
        assertEquals(valid.map { it.uri.toString() }, listOf("HTTPS://b.example"))
        assertEquals(ServerLink.TYPES[valid[0].type!!], "report_bug")
    }

    private fun failure(error: String, message: String = error, status: Int = 403) = MinecraftAPIException(status, MinecraftAPIError("/session/minecraft/join", errorType = error, error = error, errorMessage = message))

    private fun reasonFor(error: Throwable): String {
        val session = createSession()
        session.server = ServerData("A", "a")
        var reason: String? = null
        session.events.listen<KickEvent> { reason = it.reason.message }
        assertFalse(EncryptionS2CP.join(session) { throw error })
        return reason!!
    }

    private fun loginFailed(key: String) = IntegratedLanguage.LANGUAGE.forceTranslate(
        libreblock("disconnect.loginFailedInfo"),
        IntegratedLanguage.LANGUAGE.forceTranslate(minecraft(key)),
    ).message

    fun `session service failures disconnect except for lan worlds`() {
        val lan = createSession()
        lan.server = ServerData("LAN World", "192.168.1.5:25565", ServerData.Kinds.LAN)
        assertTrue(EncryptionS2CP.join(lan) { throw failure("AuthenticationUnavailableException") })

        assertEquals(reasonFor(failure("AuthenticationUnavailableException")), loginFailed("disconnect.loginFailedInfo.serversUnavailable"))
        assertEquals(reasonFor(failure("InvalidCredentialsException")), loginFailed("disconnect.loginFailedInfo.invalidSession"))
        assertEquals(reasonFor(failure("InsufficientPrivilegesException")), loginFailed("disconnect.loginFailedInfo.insufficientPrivileges"))
        assertEquals(reasonFor(failure("UserBannedException")), loginFailed("disconnect.loginFailedInfo.userBanned"))
        assertEquals(reasonFor(failure("UserMigratedException")), loginFailed("disconnect.loginFailedInfo.userBanned"))
        assertEquals(reasonFor(failure("OtherException", "service message")), IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("disconnect.loginFailedInfo"), "service message").message)
        assertEquals(reasonFor(MinecraftAPIException(503, null)), loginFailed("disconnect.loginFailedInfo.serversUnavailable"))
        assertTrue(EncryptionS2CP.join(createSession()) {})
        val stalled = createSession()
        var stalledReason: String? = null
        stalled.events.listen<KickEvent> { stalledReason = it.reason.message }
        assertFalse(EncryptionS2CP.join(stalled) { throw IOException("service down") })
        assertNull(stalledReason)
    }

    fun `core pack server links dialog`() {
        val session = createSession()
        session.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://a.example")))
        assertNull(session.dialogs.pauseScreenDialog(true))
        session.serverLinks = emptyList()
        session.coreDialogs()
        assertNull(session.dialogs.pauseScreenDialog(session.serverLinks.isNotEmpty()))
        session.serverLinks = listOfNotNull(ServerLink.of(ServerLinksS2CP.Link(ServerLinksS2CP.Label.BuiltIn(0), "https://a.example")))
        val id = session.dialogs.pauseScreenDialog(session.serverLinks.isNotEmpty())
        assertEquals(id, DialogRegistry.SERVER_LINKS)
        val dialog = session.dialogs[id!!]!!
        val type = dialog.type as DialogType.ServerLinks
        assertEquals(type.columns, 1)
        assertEquals(type.buttonWidth, 310)
        assertTrue(dialog.canCloseWithEscape)
        assertEquals(type.exit!!.width, 200)
        assertEquals(type.exit!!.label.message, session.language.forceTranslate(minecraft("gui.back")).message)
        assertEquals(dialog.title.message, session.language.forceTranslate(minecraft("menu.server_links.title")).message)
        assertNull(session.server)
    }
}
