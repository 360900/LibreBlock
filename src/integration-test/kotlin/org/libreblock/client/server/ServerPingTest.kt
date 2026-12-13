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

package org.libreblock.client.server

import org.libreblock.LibreBlockSIT
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["network"])
class ServerPingTest {

    @BeforeMethod
    fun setup() {
        LibreBlockSIT.setup()
        OtherProfileManager.selected = OtherProfile()
    }

    fun `reads status and latency`() {
        FakeStatusServer(online = 7, slots = 20).use { server ->
            val session = StatusSession("127.0.0.1:${server.port}", Versions.AUTOMATIC)
            try {
                session.ping()
                await { session.state == StatusSessionStates.PING_DONE || session.state == StatusSessionStates.ERROR }

                assertEquals(StatusSessionStates.PING_DONE, session.state)
                assertEquals(7, session.status?.usedSlots)
                assertEquals(20, session.status?.slots)
                assertEquals("Test server", session.status?.motd?.message)
                assertNotNull(session.pong)
            } finally {
                session.terminate()
            }
        }
    }

    fun `reports a refused connection`() {
        val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val port = socket.localPort
        socket.close()

        val session = StatusSession("127.0.0.1:$port", Versions.AUTOMATIC)
        try {
            session.ping()
            await { session.state == StatusSessionStates.ERROR }

            assertEquals(StatusSessionStates.ERROR, session.state)
            assertNotNull(session.error)
        } finally {
            session.terminate()
        }
    }

    fun `pinger marks a 26_4 server successful with its player sample`() {
        FakeStatusServer(online = 3, slots = 10, protocol = 778, sample = ""","sample":[{"id":"00000000-0000-0000-0000-000000000000","name":"Anonymous Player"}]""").use { server ->
            val data = ServerData("Test", "127.0.0.1:${server.port}")
            val pinger = ServerPinger()
            pinger.ping(data)
            assertEquals(ServerPingState.PINGING, data.state)
            await { data.state == ServerPingState.SUCCESSFUL }

            assertEquals(778, data.protocol)
            assertEquals("1.20.1", data.version.message)
            assertEquals("Test server", data.motd.message)
            assertTrue(data.ping >= 0)
            assertEquals(2, data.players.size)
            pinger.tick()
        }
    }

    fun `pinger marks protocols the translation does not reach incompatible`() {
        for (protocol in intArrayOf(5, 779)) FakeStatusServer(online = 7, slots = 20, protocol = protocol).use { server ->
            val data = ServerData("Test", "127.0.0.1:${server.port}")
            ServerPinger().ping(data)
            await { data.state == ServerPingState.INCOMPATIBLE }
            assertEquals(protocol, data.protocol)
        }
    }

    /** ui/multiplayer-realms §4.4: advertised status and latency. ViaVersion extends compatibility (15de34af8). */
    fun `pinger keeps the advertised version and latency for translated releases`() {
        val releases = mapOf(
            774 to "1.21.11", 769 to "1.21.4", 766 to "1.20.6", 763 to "1.20.1",
            762 to "1.19.4", 754 to "1.16.5", 340 to "1.12.2", 47 to "1.8.9",
        )
        for ((protocol, version) in releases) {
            FakeStatusServer(online = 7, slots = 20, protocol = protocol, version = version).use { server ->
                val data = ServerData("Test", "127.0.0.1:${server.port}")
                ServerPinger().ping(data)
                await { data.state == ServerPingState.SUCCESSFUL }
                assertEquals(protocol, data.protocol)
                assertEquals(version, data.version.message)
                assertEquals(7 to 20, data.playerCount)
                assertTrue(data.ping >= 0)
            }
        }
    }

    fun `pinger marks a refused server unreachable`() {
        val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val port = socket.localPort
        socket.close()

        val data = ServerData("Test", "127.0.0.1:$port")
        ServerPinger().ping(data)
        await { data.state == ServerPingState.UNREACHABLE }
        assertEquals(ServerPinger.cannotConnect().message, data.motd.message)
    }

    fun `pinger falls back to the legacy ping`() {
        val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val thread = Thread({
            runCatching {
                socket.accept().use { it.getInputStream().readPacket() }
                socket.accept().use { connection ->
                    val input = DataInputStream(connection.getInputStream())
                    val request = ByteArray(LegacyPing.request("127.0.0.1", socket.localPort).size)
                    input.readFully(request)
                    val text = "§1\u0000127\u00001.6.4\u0000Hello\u00003\u000020"
                    val output = DataOutputStream(connection.getOutputStream())
                    output.writeByte(0xFF)
                    output.writeShort(text.length)
                    output.writeChars(text)
                    output.flush()
                }
            }
        }, "Fake legacy server").apply { isDaemon = true; start() }
        try {
            val data = ServerData("Old", "127.0.0.1:${socket.localPort}")
            ServerPinger().ping(data)
            await { data.state == ServerPingState.INCOMPATIBLE }
            assertEquals("1.6.4", data.version.message)
            assertEquals("Hello", data.motd.message)
        } finally {
            socket.close()
            thread.join(1000)
        }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = TimeSource.Monotonic.markNow() + 10.seconds
        while (!condition()) {
            check(!deadline.hasPassedNow()) { "Timed out waiting for status session" }
            Thread.sleep(10)
        }
    }

    private class FakeStatusServer(
        private val online: Int,
        private val slots: Int,
        private val protocol: Int = 763,
        private val sample: String = "",
        private val version: String = "1.20.1",
    ) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val port get() = socket.localPort
        private val thread = Thread({ serve() }, "Fake status server").apply {
            isDaemon = true
            start()
        }

        private fun serve() {
            try {
                socket.accept().use { connection ->
                    val input = DataInputStream(BufferedInputStream(connection.getInputStream()))
                    val output = DataOutputStream(BufferedOutputStream(connection.getOutputStream()))

                    input.readPacket() // handshake
                    input.readPacket() // status request

                    val json = """{"version":{"name":"$version","protocol":$protocol},"players":{"max":$slots,"online":$online$sample},"description":{"text":"Test server"}}"""
                    val status = ByteArrayOutputStream()
                    writeVarInt(status, 0)
                    writeString(status, json)
                    output.writePacket(status.toByteArray())

                    val ping = input.readPacket()
                    val payload = ByteArrayOutputStream()
                    writeVarInt(payload, 1)
                    payload.write(ping, ping.size - Long.SIZE_BYTES, Long.SIZE_BYTES)
                    output.writePacket(payload.toByteArray())
                }
            } catch (_: Throwable) {
            }
        }

        override fun close() {
            socket.close()
            thread.join(1000)
        }
    }
}

private fun InputStream.readPacket(): ByteArray {
    val length = readVarInt()
    val data = ByteArray(length)
    var offset = 0
    while (offset < length) {
        val read = read(data, offset, length - offset)
        if (read < 0) throw java.io.EOFException()
        offset += read
    }
    return data
}

private fun DataOutputStream.writePacket(payload: ByteArray) {
    writeVarInt(payload.size)
    write(payload)
    flush()
}

private fun InputStream.readVarInt(): Int {
    var result = 0
    var shift = 0
    while (true) {
        val read = read()
        if (read < 0) throw java.io.EOFException()
        result = result or ((read and 0x7F) shl shift)
        if (read and 0x80 == 0) return result
        shift += 7
        check(shift < 35) { "VarInt too long" }
    }
}

private fun writeVarInt(output: java.io.OutputStream, value: Int) {
    var current = value
    while (true) {
        if (current and 0x7F.inv() == 0) {
            output.write(current)
            return
        }
        output.write((current and 0x7F) or 0x80)
        current = current ushr 7
    }
}

private fun writeString(output: java.io.OutputStream, value: String) {
    val bytes = value.toByteArray(Charsets.UTF_8)
    writeVarInt(output, bytes.size)
    output.write(bytes)
}

private fun DataOutputStream.writeVarInt(value: Int) = writeVarInt(this, value)
