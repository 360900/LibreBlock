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

package org.libreblock.protocol.via

import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The embedded ViaVersion joins servers of older releases: which releases it covers, and how it sits in the network pipeline. */
class ViaTranslationTest {

    private fun packet(vararg data: Int) = ArbitraryByteArray(0, data.size, ByteArray(data.size) { data[it].toByte() })

    private fun bytes(data: ArbitraryByteArray) = data.array.copyOfRange(data.offset, data.offset + data.size).map { it.toInt() and 0xFF }

    private fun handshake(): ArbitraryByteArray {
        val buffer = OutByteBuffer()
        buffer.writeVarInt(0)
        HandshakeC2SP("127.0.0.1", 25565, HandshakeC2SP.Actions.PLAY, 778).write(buffer)
        val array = buffer.toArray()
        return ArbitraryByteArray(0, array.size, array)
    }

    /** A pipeline like the client's, with recorders in place of the packet codec. */
    private fun channel(protocol: Int, received: MutableList<Any>): EmbeddedChannel {
        val channel = EmbeddedChannel()
        channel.pipeline().addLast(PacketDecoder.NAME, object : ChannelInboundHandlerAdapter() {
            override fun channelRead(context: ChannelHandlerContext, message: Any) {
                received += message
            }
        })
        channel.pipeline().addLast(PacketEncoder.NAME, ChannelOutboundHandlerAdapter())
        ViaTranslation.inject(channel, protocol, null)
        return channel
    }

    @Test
    fun `older releases are translated, this client's own and unknown ones are not`() {
        assertFalse(ViaTranslation.supports(778))
        assertTrue(ViaTranslation.supports(777))
        assertTrue(ViaTranslation.supports(774))
        assertTrue(ViaTranslation.supports(763))
        assertTrue(ViaTranslation.supports(340))
        assertTrue(ViaTranslation.supports(47))
        assertFalse(ViaTranslation.supports(5))
        assertFalse(ViaTranslation.supports(0))
        assertFalse(ViaTranslation.supports(-1))
        assertFalse(ViaTranslation.supports(779))
        assertFalse(ViaTranslation.supports(0x40000000 or 300))
    }

    @Test
    fun `every release from 1_8 to 26_3 is translated except 1_9_1`() {
        val releases = ProtocolVersion.getProtocols().filter { it.versionType == VersionType.RELEASE && it.newerThanOrEqualTo(ProtocolVersion.v1_8) && it.olderThan(ViaTranslation.CLIENT) }
        assertTrue(releases.size > 40)
        assertEquals(listOf(ProtocolVersion.v1_9_1), releases.filterNot { ViaTranslation.supports(it.originalVersion) })
        for (release in releases - ProtocolVersion.v1_9_1) assertNotNull(Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, release), "No path to ${release.name}")
    }

    /** data/core-pack-variants 5: temperate (model normal) and warm (model warm, coral texture). */
    @Test
    fun `zombie nautilus variants made up for a server before 1_21_11 are the core pack's`() {
        val registry = minecraft("zombie_nautilus_variant")
        val placeholder = listOf(minecraft("pale") to mapOf("asset_id" to "entity/zombie_nautilus/temperate", "spawn_conditions" to emptyList<Any>()))
        val entries = ViaTranslation.registryEntries(ProtocolVersion.v1_21_4.version, registry, placeholder)
        assertEquals(listOf(minecraft("temperate"), minecraft("warm")), entries.map { it.first })
        assertEquals(listOf("minecraft:entity/nautilus/zombie_nautilus", "minecraft:entity/nautilus/zombie_nautilus_coral"), entries.map { (it.second as Map<*, *>)["asset_id"] })
        assertEquals(listOf("normal", "warm"), entries.map { (it.second as Map<*, *>)["model"] })
        assertEquals(entries, ViaTranslation.registryEntries(ProtocolVersion.v1_20_5.version, registry, placeholder))
        assertSame(placeholder, ViaTranslation.registryEntries(ProtocolVersion.v1_21_11.version, registry, placeholder))
        assertSame(placeholder, ViaTranslation.registryEntries(778, registry, placeholder))
        assertSame(placeholder, ViaTranslation.registryEntries(ProtocolVersion.v1_21_4.version, minecraft("pig_variant"), placeholder))
    }

    @Test
    fun `the handshake announces the server's protocol`() {
        val channel = channel(774, ArrayList())
        channel.writeOutbound(handshake())
        val buffer = InByteBuffer(channel.readOutbound<ArbitraryByteArray>())
        assertEquals(0, buffer.readVarInt())
        assertEquals(774, buffer.readVarInt())
        assertEquals("127.0.0.1", buffer.readString())
        assertEquals(25565, buffer.readUnsignedShort())
        assertEquals(2, buffer.readVarInt())
        assertNull(channel.readOutbound())
    }

    @Test
    fun `an old server's compression is applied through apply options`() {
        val received = ArrayList<Any>()
        val channel = channel(774, received)
        channel.writeOutbound(handshake())
        channel.writeInbound(packet(3, 0x80, 0x02))
        assertEquals(listOf(listOf(3, 0x80, 0x02), listOf(6, 2)), received.map { bytes(it as ArbitraryByteArray) })
    }

    @Test
    fun `a packet the old server has no equivalent for is dropped without an error`() {
        val channel = channel(774, ArrayList())
        channel.writeOutbound(handshake())
        channel.readOutbound<ArbitraryByteArray>()
        val future = channel.writeAndFlush(packet(5))
        assertTrue(future.isSuccess)
        assertNull(channel.readOutbound())
    }

    @Test
    fun `packets released while a packet is handled are read after it`() {
        val events = ArrayList<String>()
        val channel = EmbeddedChannel()
        channel.pipeline().addLast(ViaDecoder.NAME, ChannelInboundHandlerAdapter())
        channel.pipeline().addLast(ViaInboundArrays.NAME, ViaInboundArrays())
        channel.pipeline().addLast(object : ChannelInboundHandlerAdapter() {
            override fun channelRead(context: ChannelHandlerContext, message: Any) {
                val id = bytes(message as ArbitraryByteArray).first()
                events += "read $id"
                if (id == 1) context.pipeline().context(ViaDecoder.NAME).fireChannelRead(Unpooled.wrappedBuffer(byteArrayOf(2)))
                events += "handled $id"
            }
        })
        channel.writeInbound(Unpooled.wrappedBuffer(byteArrayOf(1)))
        channel.writeInbound(Unpooled.wrappedBuffer(byteArrayOf(3)))
        assertEquals(listOf("read 1", "handled 1", "read 2", "handled 2", "read 3", "handled 3"), events)
    }
}
