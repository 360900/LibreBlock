/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.common

import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.client.DisconnectReport
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.server.ServerData
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.ServerLink
import org.libreblock.protocol.network.session.play.ServerLink.Companion.find
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.net.URI

@Test(groups = ["network"])
class ServerLinksTest {

    private fun links(session: PlaySession, vararg links: Pair<Any, String>): ServerLinksS2CP {
        val body = OutByteBuffer().apply {
            writeVarInt(links.size)
            for ((label, url) in links) {
                if (label is Int) {
                    writeBoolean(true)
                    writeVarInt(label)
                } else {
                    writeBoolean(false)
                    writeBareByteArray(byteArrayOf(0x08, 0x00, label.toString().length.toByte()) + label.toString().toByteArray())
                }
                writeString(url)
            }
        }.toArray()
        return ServerLinksS2CP(PlayInByteBuffer(body, session))
    }

    private fun details(session: PlaySession, vararg details: Pair<String, String>) {
        val body = OutByteBuffer().apply {
            writeVarInt(details.size)
            for ((key, value) in details) {
                writeString(key)
                writeString(value)
            }
        }.toArray()
        CustomReportDetailsS2CP(PlayInByteBuffer(body, session)).handle(session)
    }

    fun `invalid links are skipped`() {
        val session = createSession()
        links(session, 0 to "https://a.test/1", 0 to "http://b.test/2", 1 to "ftp://c.test", 2 to "bad uri", "X" to "HTTPS://D.TEST/p").handle(session)
        assertEquals(session.serverLinks.map { it.type to it.uri }, listOf(0 to URI("https://a.test/1"), 0 to URI("http://b.test/2"), null to URI("HTTPS://D.TEST/p")))
        assertEquals(session.serverLinks[2].name(null).message, "X")
        assertEquals(session.serverLinks.find(ServerLink.REPORT_BUG)?.uri, URI("https://a.test/1"))
    }

    fun `only invalid links clear the list`() {
        val session = createSession()
        links(session, 3 to "https://a.test", 4 to "https://b.test").handle(session)
        assertEquals(session.serverLinks.size, 2)
        links(session, 0 to "javascript:alert(1)").handle(session)
        assertEquals(session.serverLinks, emptyList<ServerLink>())
        links(session, 0 to "https://a.test").handle(session)
        links(session).handle(session)
        assertEquals(session.serverLinks, emptyList<ServerLink>())
    }

    fun `missing scheme is skipped`() {
        val session = createSession()
        links(session, 0 to "a.test/1", 0 to "//a.test/1").handle(session)
        assertEquals(session.serverLinks, emptyList<ServerLink>())
    }

    fun `report details replace the stored map`() {
        val session = createSession()
        details(session, "a" to "1", "b" to "2")
        assertEquals(session.reportDetails, mapOf("a" to "1", "b" to "2"))
        details(session, "c" to "3")
        assertEquals(session.reportDetails, mapOf("c" to "3"))
        details(session)
        assertEquals(session.reportDetails, emptyMap<String, String>())
    }

    fun `reconfiguration keeps details and links`() {
        val session = createSession()
        val connection = NetworkConnection(ServerAddress("test"), false).apply { state = ProtocolStates.PLAY }
        PlaySession::connection.field.set(session, connection)
        details(session, "a" to "1")
        links(session, 0 to "https://a.test").handle(session)
        connection.state = ProtocolStates.CONFIGURATION
        connection.state = ProtocolStates.PLAY
        assertEquals(session.reportDetails, mapOf("a" to "1"))
        assertEquals(session.serverLinks.size, 1)
    }

    fun `transfer destination starts empty`() {
        val session = createSession()
        details(session, "a" to "1")
        links(session, 0 to "https://a.test").handle(session)
        val destination = PlaySession(NetworkConnection(ServerAddress("h"), false, transfer = true), session.account, session.version, session.profiles, session.cookies.copy())
        assertEquals(destination.reportDetails, emptyMap<String, String>())
        assertEquals(destination.serverLinks, emptyList<ServerLink>())
    }

    fun `incoming packet crash sections`() {
        val session = createSession()
        details(session, "a" to "1")
        val report = CrashReport("X", OutOfMemoryError())
        ClientCrashes.packet(report, "set_time", ProtocolStates.PLAY, session)
        assertEquals(report.sections.map { it.title }, listOf("Incoming Packet", "Connection", "Custom Server Details"))
        assertEquals(report.sections[1].entries.map { it.first }, listOf("Protocol", "Flow", "Is Local", "Server type", "Server brand"))
        assertEquals(report.sections[1]["Is Local"], "true")
        assertEquals(report.sections[2]["a"], "1")
    }

    fun `disconnect report`() {
        val session = createSession()
        val empty = DisconnectReport.build(session, IllegalStateException("test")).text()
        assertFalse(empty.contains("Custom Server Details"))
        assertFalse(empty.contains("Server bug reporting link"))
        assertTrue(empty.contains("Server brand: "))

        details(session, "a" to "1")
        links(session, 1 to "https://c.test", 0 to "https://a.test/1", 0 to "https://b.test").handle(session)
        val report = DisconnectReport.build(session, IllegalStateException("test")).text()
        assertTrue(report.lines()[2] == "// Server bug reporting link: https://a.test/1", report)
        assertTrue(report.contains("-- Connection --"))
        assertTrue(report.contains("Is Local: true"))
        assertTrue(report.contains("Server type: <none>"))
        assertTrue(report.contains("-- Custom Server Details --\nDetails:\n\ta: 1"))
    }

    fun `disconnect report server type follows the server entry`() {
        val session = createSession()
        for ((kind, type) in listOf(ServerData.Kinds.LAN to "LAN", ServerData.Kinds.REALM to "REALM", ServerData.Kinds.OTHER to "OTHER")) {
            session.server = ServerData("A", "a", kind)
            assertTrue(DisconnectReport.build(session, IllegalStateException("test")).text().contains("Server type: $type"))
        }
    }
}
