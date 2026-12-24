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

package org.libreblock.client

import java.net.SocketException
import java.io.IOException
import io.netty.channel.ConnectTimeoutException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import io.netty.handler.codec.DecoderException
import io.netty.handler.timeout.ReadTimeoutException
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import java.io.EOFException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.ClosedChannelException
import java.util.concurrent.TimeoutException

class DisconnectMessagesTest {

    companion object {
        @JvmStatic
        @BeforeAll
        fun loadLanguage() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
            IntegratedLanguage.load("en_us")
        }
    }

    @Test
    fun `titles by phase`() {
        assertEquals("Couldn't connect to the server.", DisconnectMessages.title(transfer = false, configured = false).message)
        assertEquals("Failed to transfer to the server", DisconnectMessages.title(transfer = true, configured = false).message)
        assertEquals("Lost connection to the server", DisconnectMessages.title(transfer = true, configured = true).message)
        assertEquals("Couldn't start Quick Play", DisconnectMessages.title(transfer = false, configured = false, quickPlay = true).message)
        assertEquals("Lost connection to the server", DisconnectMessages.title(transfer = false, configured = true, quickPlay = true).message)
    }

    @Test
    fun `reports only packet errors and internal exceptions`() {
        assertTrue(DisconnectMessages.reportable(PacketHandleException(IllegalStateException())))
        assertTrue(DisconnectMessages.reportable(RuntimeException("boom")))
        assertFalse(DisconnectMessages.reportable(null))
        assertFalse(DisconnectMessages.reportable(SocketTimeoutException()))
        assertFalse(DisconnectMessages.reportable(RuntimeException(EOFException())))
        assertFalse(DisconnectMessages.reportable(DecoderException(ReadTimeoutException.INSTANCE)))
    }

    @Test
    fun `connect failures strip the address`() {
        assertEquals("Connection refused: ", DisconnectMessages.connectFailed(RuntimeException("wrapper", ConnectException("Connection refused: /127.0.0.1:25700")), "/127.0.0.1:25700").message)
        assertEquals("Can't resolve that server address", DisconnectMessages.connectFailed(UnknownHostException("example.invalid")).message)
    }

    @Test
    fun `connect failures strip the resolved address on the default port`() {
        assertEquals("Connection refused: ", DisconnectMessages.connectFailed(ConnectException("Connection refused: /127.0.0.1:25565"), ServerAddress("127.0.0.1")).message)
        assertEquals("Connection refused: ", DisconnectMessages.connectFailed(ConnectException("Connection refused: localhost/127.0.0.1:25565"), ServerAddress("localhost")).message)
        assertEquals("timed out: ", DisconnectMessages.connectFailed(ConnectException("timed out: example.org:25700"), ServerAddress("example.org", 25700)).message)
    }

    @Test
    fun `a connection lost before the login has the reason of a lost connection`() {
        assertEquals("The server closed the connection", DisconnectMessages.connectFailed(ClosedChannelException()).message)
        assertEquals("The connection timed out", DisconnectMessages.connectFailed(TimeoutException("Session timed out after 30s")).message)
    }

    @Test
    fun `established connection reasons`() {
        assertEquals("You were disconnected", DisconnectMessages.reason(null).message)
        assertEquals("The connection timed out", DisconnectMessages.reason(SocketTimeoutException()).message)
        assertEquals("The server closed the connection", DisconnectMessages.reason(RuntimeException(EOFException())).message)
        assertEquals("Internal Exception: java.lang.RuntimeException: boom", DisconnectMessages.reason(RuntimeException("boom")).message)
        assertEquals("Internal Exception: java.lang.IllegalArgumentException: bad", DisconnectMessages.reason(PacketReadException(IllegalArgumentException("bad"))).message)
    }

    @Test
    fun `login client errors show their own description`() {
        assertEquals("boom", DisconnectMessages.reason(RuntimeException("boom"), login = true).message)
        assertEquals("duplicate key", DisconnectMessages.reason(PacketHandleException(IllegalStateException("duplicate key")), login = true).message)
        assertEquals("bad frame", DisconnectMessages.reason(PacketReadException(IllegalArgumentException("bad frame")), login = true).message)
        assertEquals("A network packet error occurred", DisconnectMessages.reason(PacketHandleException(IllegalStateException("duplicate key"))).message)
    }

    @Test
    fun `log text only for connections that ended without a fault`() {
        assertEquals("timed out, nothing received for 30s", DisconnectMessages.expected(ReadTimeoutException.INSTANCE))
        assertEquals("timed out, nothing received for 30s", DisconnectMessages.expected(DecoderException(ReadTimeoutException.INSTANCE)))
        assertEquals("timed out", DisconnectMessages.expected(SocketTimeoutException()))
        assertEquals("the server closed the connection", DisconnectMessages.expected(RuntimeException(EOFException())))
        for (text in listOf("Connection reset", "Connection reset by peer", "Broken pipe", "An existing connection was forcibly closed by the remote host")) {
            assertEquals("the server went away", DisconnectMessages.expected(IOException(text), connection = true))
            assertEquals("the server went away", DisconnectMessages.expected(RuntimeException(SocketException(text)), connection = true))
            assertNull(DisconnectMessages.expected(RuntimeException(SocketException(text))), "an asset download")
        }
        assertNull(DisconnectMessages.expected(IOException("No space left on device"), connection = true))
        assertNull(DisconnectMessages.expected(ConnectException("Connection reset"), connection = true))
        assertNull(DisconnectMessages.expected(PacketHandleException(IOException("Connection reset")), connection = true))
        assertNull(DisconnectMessages.expected(RuntimeException("boom")))
        assertNull(DisconnectMessages.expected(PacketHandleException(IllegalStateException())))
        assertNull(DisconnectMessages.expected(PacketHandleException(IOException("Connection reset"))))
    }

    private fun refused(message: String) = ConnectException("$message: localhost/127.0.0.1:25700").apply { initCause(ConnectException(message)) }

    @Test
    fun `connect failures hide the native transport's system call`() {
        val address = ServerAddress("localhost", 25700)
        assertEquals("Connection refused", DisconnectMessages.connectFailed(refused("finishConnect(..) failed with error(-111): Connection refused"), address).message)
        assertEquals("Connection refused", DisconnectMessages.connectFailed(refused("finishConnect(..) failed: Connection refused"), address).message)
        assertEquals("Internal Exception: java.io.IOException: Connection reset by peer", DisconnectMessages.reason(IOException("recvAddress(..) failed with error(-104): Connection reset by peer")).message)
        assertEquals("Connection reset by peer", DisconnectMessages.reason(IOException("recvAddress(..) failed with error(-104): Connection reset by peer"), login = true).message)
    }

    @Test
    fun `failed connections have a short log text`() {
        assertEquals("Connection refused", DisconnectMessages.unreachable(refused("finishConnect(..) failed with error(-111): Connection refused")))
        assertEquals("unknown host", DisconnectMessages.unreachable(RuntimeException(UnknownHostException("example.invalid"))))
        assertEquals("timed out", DisconnectMessages.unreachable(ConnectTimeoutException("connection timed out after 30000 ms: /127.0.0.1:25700")))
        assertNull(DisconnectMessages.unreachable(RuntimeException("boom")))
        assertEquals("the server went away", DisconnectMessages.expected(IOException("recvAddress(..) failed with error(-104): Connection reset by peer"), connection = true))
        assertEquals("the server went away", DisconnectMessages.expected(DecoderException(SocketException("Connection reset")), connection = true))
        assertNull(DisconnectMessages.expected(IOException("No space left on device")))
    }
}
