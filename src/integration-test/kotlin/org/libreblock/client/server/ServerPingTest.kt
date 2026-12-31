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

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import org.libreblock.LibreBlockSIT
import org.libreblock.client.DisconnectMessages
import org.libreblock.config.profile.ProfileTestUtil
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.modding.event.events.session.status.StatusSessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.status.StatusPingException
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.network.session.status.StatusSessionStates
import org.libreblock.protocol.versions.Versions
import org.libreblock.terminal.arguments.connect.AutoConnectArgument
import org.libreblock.terminal.arguments.connect.ConnectArgument
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.expectThrows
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
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["network"])
class ServerPingTest {

    @BeforeMethod
    fun setup() {
        LibreBlockSIT.setup()
        ProfileTestUtil.select()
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

    fun `reads a status reply above 64 KiB`() {
        val description = "\u20ac".repeat(30000)
        FakeStatusServer(online = 7, slots = 20, description = description).use { server ->
            val session = StatusSession("127.0.0.1:${server.port}", Versions.AUTOMATIC)
            try {
                session.ping()
                await { session.state == StatusSessionStates.PING_DONE || session.state == StatusSessionStates.ERROR }

                assertEquals(StatusSessionStates.PING_DONE, session.state)
                assertEquals(description, session.status?.motd?.message)
            } finally {
                session.terminate()
            }
        }
    }

    fun `a join without a ping asks for the protocol`() {
        FakeStatusServer(online = 0, slots = 20, protocol = 47, version = "1.8.9").use { assertEquals(ServerConnector.protocol(ServerData("Old", "127.0.0.1:${it.port}")), 47) }
        FakeStatusServer(online = 0, slots = 20, protocol = 47, version = "1.8.9", pong = false).use { assertEquals(ServerConnector.protocol(ServerData("Hangs up", "127.0.0.1:${it.port}")), 47) }
        val port = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { it.localPort }
        assertEquals(ServerConnector.protocol(ServerData("Gone", "127.0.0.1:$port")), 778)
        assertEquals(ServerConnector.protocol(ServerData("Pinged", "127.0.0.1:$port").also { it.answered(765) }), 765)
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

    /** Accepts connections and drops each one after reading the status request, with a reset or a plain close. Legacy pings are dropped at their first byte. */
    private fun dropping(reset: Boolean, test: (address: String) -> Unit) = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { socket ->
        val thread = Thread {
            runCatching {
                while (true) socket.accept().use {
                    val buffered = BufferedInputStream(it.getInputStream())
                    buffered.mark(1)
                    if (buffered.read() == 0xFE) return@use
                    buffered.reset()
                    val input = DataInputStream(buffered)
                    repeat(2) { input.readPacket() }
                    if (reset) it.setSoLinger(true, 0)
                }
            }
        }.apply { isDaemon = true; start() }
        test("127.0.0.1:${socket.localPort}")
        socket.close()
        thread.join(1000)
    }

    fun `dropping servers close legacy pings`() {
        for (reset in listOf(false, true)) dropping(reset) { address ->
            val host = address.substringBefore(':')
            val port = address.substringAfter(':').toInt()
            val socket = Socket()
            socket.soTimeout = 2000
            val ping = runCatching { LegacyPing.ping(InetSocketAddress(host, port), host, port, socket) }
            assertTrue(ping.isSuccess, "the legacy ping was not answered or closed: ${ping.exceptionOrNull()}")
            assertNull(ping.getOrNull())
        }
    }

    fun `a version ping the server drops is one log line without a trace`() {
        for ((reset, reason) in mapOf(false to "the server closed the connection", true to "the server went away")) dropping(reset) { address ->
            val argument = object : CliktCommand() {
                val connect by ConnectArgument()
                override fun run() = Unit
            }.apply { parse(listOf("--address=$address")) }.connect
            val error = expectThrows(StatusPingException::class.java) { argument.create(Versions.AUTOMATIC, OfflineAccount("Test", null)) }
            assertEquals(LogCapture.warnings { AutoConnectArgument.logFailure(error) }, listOf("Can not connect: $reason"))
        }
    }

    fun `other errors before a join keep their trace`() {
        assertNull(DisconnectMessages.joinFailed(IllegalStateException("broken")))
        assertNull(DisconnectMessages.joinFailed(StatusPingException("test", PacketHandleException(IllegalStateException("broken")))))
        assertNull(DisconnectMessages.joinFailed(java.io.EOFException("a file")))
    }

    fun `pinger logs no trace for a server that drops the ping`() {
        for (reset in listOf(false, true)) dropping(reset) { address ->
            val errors = LogCapture.errors {
                val ended = CountDownLatch(1)
                val data = ServerData("Test", address)
                val pinger = ServerPinger()
                pinger.ping(data, changed = { if (data.motd == ServerPinger.cannotConnect()) ended.countDown() })
                assertTrue(ended.await(10, TimeUnit.SECONDS))
                Thread.sleep(200) // the legacy ping that follows is dropped too
            }
            assertEquals(errors.filter { "\tat " in it || "Exception" in it }, emptyList<String>())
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
        assertEquals((data.motd as TextComponent).color, RGBAColor(255, 0, 0))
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

    fun `a cancelled ping closes its connection, shows cannot connect and starts no legacy ping`() {
        val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val closed = CompletableFuture<Boolean>()
        val legacy = CompletableFuture<Boolean>()
        val thread = Thread({
            runCatching {
                socket.accept().use { connection ->
                    connection.soTimeout = 10_000
                    val input = connection.getInputStream()
                    input.readPacket()
                    input.readPacket()
                    closed.complete(runCatching { input.read() < 0 }.getOrDefault(false))
                }
                socket.soTimeout = 3000
                legacy.complete(runCatching { socket.accept().close() }.isSuccess)
            }
        }, "Fake silent server").apply { isDaemon = true; start() }
        try {
            val data = ServerData("Silent", "127.0.0.1:${socket.localPort}")
            val pinger = ServerPinger()
            pinger.ping(data)
            await { data.motd.message == ServerPinger.translate("multiplayer.status.pinging").message }
            pinger.cancel()

            assertEquals(ServerPinger.cannotConnect().message, data.motd.message)
            assertEquals("", data.status.message)
            assertTrue(closed.get(15, TimeUnit.SECONDS))
            assertFalse(legacy.get(15, TimeUnit.SECONDS))
            assertEquals(ServerPinger.cannotConnect().message, data.motd.message)
            assertEquals(ServerPingState.PINGING, data.state)
        } finally {
            socket.close()
            thread.join(1000)
        }
    }

    fun `a ping cancelled while it connects never opens its connection`() {
        // a full accept queue drops the ping's connection attempt, so it stays connecting until the queue has room again
        val socket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val fillers = ArrayList<Socket>()
        val session = CompletableFuture<StatusSession>()
        val address = "127.0.0.1:${socket.localPort}"
        val listener = GlobalEventMaster.listen<StatusSessionCreateEvent> { if (it.session.hostname == address) session.complete(it.session) }
        try {
            while (fillers.size < 16) {
                val filler = Socket()
                try {
                    filler.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), socket.localPort), 500)
                    fillers += filler
                } catch (_: SocketTimeoutException) {
                    filler.close()
                    break
                }
            }
            assertTrue(fillers.size < 16, "the accept queue never filled")
            val data = ServerData("Busy", address)
            val pinger = ServerPinger()
            pinger.ping(data)
            val pinging = session.get(10, TimeUnit.SECONDS)
            await { pinging.state == StatusSessionStates.ESTABLISHING }
            pinger.cancel()

            assertEquals(ServerPinger.cannotConnect().message, data.motd.message)
            for (filler in fillers) filler.close()
            repeat(fillers.size) { socket.accept().close() }
            // a connect that went on would be retried within 3 seconds and land here
            socket.soTimeout = 5000
            assertFalse(runCatching { socket.accept().close() }.isSuccess, "the cancelled ping still connected")
            assertEquals(ServerPinger.cannotConnect().message, data.motd.message)
            assertEquals("", data.status.message)
            assertEquals(StatusSessionStates.WAITING, pinging.state)
        } finally {
            GlobalEventMaster.unregister(listener)
            for (filler in fillers) filler.close()
            socket.close()
        }
    }

    fun `a ping waiting for its legacy fallback survives tick and cancel stops the fallback`() {
        // legacy pings that never get a reply hold all five pool threads, so the target's fallback waits in the queue
        val stall = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val held = Collections.synchronizedList(ArrayList<Socket>())
        val stalled = CountDownLatch(5)
        val staller = Thread({
            runCatching {
                while (true) {
                    val connection = stall.accept()
                    val input = connection.getInputStream()
                    val first = input.read()
                    if (first == 0xFE) {
                        held += connection
                        stalled.countDown()
                    } else {
                        // the handshake's length is its first byte; closing after the status request makes the ping fall back
                        connection.use { input.readNBytes(first); input.readPacket() }
                    }
                }
            }
        }, "Fake stalling legacy server").apply { isDaemon = true; start() }
        val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val legacy = CompletableFuture<Boolean>()
        val fail = CountDownLatch(1)
        val target = Thread({
            runCatching {
                socket.accept().use { connection ->
                    val input = connection.getInputStream()
                    input.readPacket()
                    input.readPacket()
                    fail.await(30, TimeUnit.SECONDS)
                }
                socket.soTimeout = 5000
                legacy.complete(runCatching { socket.accept().close() }.isSuccess)
            }
        }, "Fake modern-only server").apply { isDaemon = true; start() }
        try {
            val data = ServerData("Old", "127.0.0.1:${socket.localPort}")
            val pinger = ServerPinger()
            pinger.ping(data)
            await { data.motd.message == ServerPinger.translate("multiplayer.status.pinging").message }

            val stallers = ServerPinger()
            repeat(5) { stallers.ping(ServerData("Stall $it", "127.0.0.1:${stall.localPort}")) }
            assertTrue(stalled.await(15, TimeUnit.SECONDS), "the legacy pings did not hold the pool")

            fail.countDown()
            await { data.motd.message == ServerPinger.cannotConnect().message }
            pinger.tick()
            pinger.cancel()
            synchronized(held) { for (connection in held) connection.close() }

            assertFalse(legacy.get(15, TimeUnit.SECONDS), "the cancelled ping still ran its legacy fallback")
            assertEquals(ServerPinger.cannotConnect().message, data.motd.message)
            assertEquals(ServerPingState.PINGING, data.state)
        } finally {
            stall.close()
            socket.close()
            synchronized(held) { for (connection in held) connection.close() }
            staller.join(1000)
            target.join(1000)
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
        private val description: String = "Test server",
        private val pong: Boolean = true,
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

                    val json = """{"version":{"name":"$version","protocol":$protocol},"players":{"max":$slots,"online":$online$sample},"description":{"text":"$description"}}"""
                    val status = ByteArrayOutputStream()
                    writeVarInt(status, 0)
                    writeString(status, json)
                    output.writePacket(status.toByteArray())

                    if (!pong) return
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
