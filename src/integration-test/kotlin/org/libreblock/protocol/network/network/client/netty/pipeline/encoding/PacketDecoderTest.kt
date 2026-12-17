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
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import org.libreblock.protocol.network.network.client.netty.exceptions.type.PacketNotAvailableException
import org.libreblock.protocol.network.network.client.netty.exceptions.type.UnknownPacketIdException
import org.libreblock.protocol.network.network.client.netty.packet.receiver.QueuedS2CP
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.play.PongS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import io.netty.handler.codec.DecoderException
import io.netty.handler.codec.EncoderException
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["network"])
class PacketDecoderTest {
    private val payload = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte())

    private fun client(state: ProtocolStates = ProtocolStates.PLAY): NettyClient {
        val connection = NetworkConnection(ServerAddress("test"), false)
        val session = createSession(version = "1.20.4")
        session::connection.forceSet(connection)
        val client = NettyClient(connection, session)
        connection.state = state
        return client
    }

    private fun ArbitraryByteArray.decode(): QueuedS2CP<PongS2CP> = PacketDecoder(client()).decode(this).unsafeCast()

    fun `decode no offset`() {
        val data = ArbitraryByteArray(0, 9, byteArrayOf(0x34) + payload)
        val decoded = data.decode().packet

        assertEquals(decoded.payload, 0x1122334455667788)
    }

    fun `decode offset, trailing`() {
        val data = ArbitraryByteArray(1, 9, byteArrayOf(0x7A, 0x34) + payload + byteArrayOf(0x12))
        val decoded = data.decode().packet

        assertEquals(decoded.payload, 0x1122334455667788)
    }

    fun `unknown packet id is a decode error in every state`() {
        for (state in arrayOf(ProtocolStates.LOGIN, ProtocolStates.CONFIGURATION, ProtocolStates.PLAY)) {
            assertThrows(UnknownPacketIdException::class.java) { PacketDecoder(client(state)).decode(ArbitraryByteArray(0, 2, byteArrayOf(0x7F, 0x00))) }
        }
    }

    fun `malformed body is a decode error`() {
        assertThrows(PacketReadException::class.java) { ArbitraryByteArray(0, 3, byteArrayOf(0x34, 0x11, 0x22)).decode() }
    }

    fun `decode errors disconnect in every state`() {
        for (state in arrayOf(ProtocolStates.LOGIN, ProtocolStates.CONFIGURATION, ProtocolStates.PLAY)) {
            val client = client(state)
            val error = PacketReadException(IndexOutOfBoundsException())
            client.handleError(DecoderException(error))
            assertSame(client.session.error, error.cause)
            assertNull(client.connection.state)
        }
        val client = client()
        client.handleError(DecoderException(UnknownPacketIdException(0x7F, ProtocolStates.PLAY, null)))
        assertTrue(client.session.error is UnknownPacketIdException)
        assertNull(client.connection.state)
    }

    fun `non critical send failures keep the connection`() {
        val client = client()
        client.handleError(EncoderException(PacketNotAvailableException(PacketType("test", false, false, null, null), ProtocolStates.PLAY, null)))
        assertNull(client.session.error)
        assertEquals(client.connection.state, ProtocolStates.PLAY)
    }
}
