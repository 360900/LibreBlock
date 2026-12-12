/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.network.client.netty.pipeline.encoding

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.NettyTestUtil.toArray
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP.Actions
import org.libreblock.protocol.packets.c2s.play.PingC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import io.netty.channel.embedded.EmbeddedChannel
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["network"])
class PacketEncoderTest {
    private val payload = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte())


    private fun PlayC2SPacket.encode(): ByteArray {
        val connection = NetworkConnection(ServerAddress("test"), false)
        val session = createSession(version = "1.20.4")
        session::connection.forceSet(connection)
        val client = NettyClient(connection, session)
        connection.state = ProtocolStates.PLAY

        val encoder = PacketEncoder(client)

        return encoder.encode(this)!!.toArray()
    }

    private fun C2SPacket.encode(): ByteArray {
        val connection = NetworkConnection(ServerAddress("test"), false)
        val session = StatusSession("test")
        session::connection.forceSet(connection)
        val client = NettyClient(connection, session)
        connection.state = ProtocolStates.HANDSHAKE

        val encoder = PacketEncoder(client)

        return encoder.encode(this)!!.toArray()
    }

    fun `encode play ping`() {
        val data = PingC2SP(0x1122334455667788).encode()

        assertEquals(data, byteArrayOf(0x1E) + payload)
    }

    private fun channel(state: ProtocolStates?): EmbeddedChannel {
        val connection = NetworkConnection(ServerAddress("test"), false)
        val session = createSession(version = "1.20.4")
        session::connection.forceSet(connection)
        val channel = EmbeddedChannel(PacketEncoder(NettyClient(connection, session)))
        connection.state = state
        return channel
    }

    fun `write encodes in the current state`() {
        val channel = channel(ProtocolStates.PLAY)
        assertTrue(channel.writeAndFlush(PingC2SP(0x1122334455667788)).isSuccess)
        assertEquals(channel.readOutbound<ArbitraryByteArray>().toArray(), byteArrayOf(0x1E) + payload)
    }

    fun `packet queued before the connection ended is dropped`() {
        val channel = channel(null)
        assertTrue(channel.writeAndFlush(PingC2SP(0x1122334455667788)).isSuccess)
        assertNull(channel.readOutbound())
    }

    fun `encode status handshake`() {
        val data = HandshakeC2SP("a", 0x22, Actions.STATUS, 0x11).encode()

        assertEquals(data, byteArrayOf(0x00, 0x11, 0x01, 'a'.code.toByte(), 0x00, 0x22, 0x01))
    }
}
