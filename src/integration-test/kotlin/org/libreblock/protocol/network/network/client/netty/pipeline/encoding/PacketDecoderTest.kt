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
import org.libreblock.client.DisconnectMessages
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketDecodeException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import org.libreblock.protocol.network.network.client.netty.exceptions.type.PacketNotAvailableException
import org.libreblock.protocol.network.network.client.netty.exceptions.type.UnknownPacketIdException
import org.libreblock.protocol.network.network.client.netty.packet.receiver.QueuedS2CP
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PongS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import io.netty.handler.codec.DecoderException
import io.netty.handler.codec.EncoderException
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test

@Test(groups = ["network"])
class PacketDecoderTest {
    private val payload = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77, 0x88.toByte())

    @BeforeClass(alwaysRun = true)
    fun `load the language`() {
        IntegratedLanguage.load("en_us")
    }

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
        for (state in arrayOf(ProtocolStates.LOGIN, ProtocolStates.CONFIGURATION)) {
            assertThrows(UnknownPacketIdException::class.java) { PacketDecoder(client(state)).decode(ArbitraryByteArray(0, 2, byteArrayOf(0x7F, 0x00))) }
        }
        val error = expectThrows(PacketDecodeException::class.java) { ArbitraryByteArray(0, 3, byteArrayOf(0xFF.toByte(), 0x7F, 0x00)).decode() }
        assertTrue(error.cause is UnknownPacketIdException)
        assertEquals(reason(error), "Internal Exception: io.netty.handler.codec.DecoderException: Received unknown packet id 16383")
    }

    fun `malformed body is a decode error`() {
        assertThrows(PacketDecodeException::class.java) { ArbitraryByteArray(0, 3, byteArrayOf(0x34, 0x11, 0x22)).decode() }
    }

    /** The reason as the disconnect screen shows it once the pipeline reported [error]. */
    private fun reason(error: Throwable): String {
        val client = client()
        client.handleError(DecoderException(error))
        assertNull(client.connection.state)
        return DisconnectMessages.reason(client.session.error).message
    }

    private fun failure(name: String, body: String): String {
        val client = client()
        val mapping = client.session.version!!.s2c
        val id = (0..0xFF).first { mapping[ProtocolStates.PLAY, it]?.name == name }
        val data = PlayPacketTestUtil.bytes(PlayPacketTestUtil.varInt(id) + body)
        return reason(expectThrows(PacketDecodeException::class.java) { PacketDecoder(client).decode(ArbitraryByteArray(0, data.size, data)) })
    }

    fun `a field that can not be read names its packet`() {
        val prefix = "Internal Exception: io.netty.handler.codec.DecoderException: "
        assertEquals(failure("boss_event", "00".repeat(16) + "04" + "07" + "00"), "${prefix}Failed to decode packet 'clientbound/minecraft:boss_event'")
        assertEquals(failure("boss_event", "00"), "${prefix}Failed to decode packet 'clientbound/minecraft:boss_event'")
        assertEquals(failure("set_border_size", "00".repeat(11)), "${prefix}java.io.IOException: Packet play/clientbound/minecraft:set_border_size (SizeWorldBorderS2CP) was larger than I expected, found 3 bytes extra whilst reading packet clientbound/minecraft:set_border_size")
    }

    /** These packets end the session before the pipeline reports the error: the first reason is the one that shows. */
    fun `a packet with an error hook ends the session with its own reason`() {
        for (name in listOf("login", "respawn")) {
            val client = client()
            val id = (0..0xFF).first { client.session.version!!.s2c[ProtocolStates.PLAY, it]?.name == name }
            val type = client.session.version!!.s2c[ProtocolStates.PLAY, id]!!
            assertNotNull(type.extra, name)
            val data = PlayPacketTestUtil.bytes(PlayPacketTestUtil.varInt(id) + "00")
            val error = expectThrows(PacketDecodeException::class.java) { PacketDecoder(client).decode(ArbitraryByteArray(0, data.size, data)) }
            assertSame(client.session.error, error)
            assertEquals(DisconnectMessages.reason(client.session.error).message, "Internal Exception: io.netty.handler.codec.DecoderException: Failed to decode packet 'clientbound/minecraft:$name'")
        }
    }

    fun `bundles that end the connection have their own reason`() {
        val prefix = "Internal Exception: io.netty.handler.codec.DecoderException: "
        assertEquals(reason(PacketDecodeException.bundleSize()), "${prefix}java.lang.IllegalStateException: Too many packets in a bundle")
        assertEquals(reason(PacketDecodeException.bundleEnd()), "${prefix}Terminal message received in bundle")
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
        client.handleError(EncoderException(PacketNotAvailableException(PacketType("test", null, null), ProtocolStates.PLAY, null)))
        assertNull(client.session.error)
        assertEquals(client.connection.state, ProtocolStates.PLAY)
    }
}
