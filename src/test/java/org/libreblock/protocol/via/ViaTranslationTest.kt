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

import com.viaversion.nbt.tag.CompoundTag
import com.viaversion.nbt.tag.StringTag
import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.data.entity.EntityTracker
import com.viaversion.viaversion.api.minecraft.BlockPosition
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntity
import com.viaversion.viaversion.api.minecraft.blockentity.BlockEntityImpl
import com.viaversion.viaversion.api.minecraft.chunks.Chunk1_18
import com.viaversion.viaversion.api.minecraft.chunks.ChunkSection
import com.viaversion.viaversion.api.minecraft.chunks.ChunkSectionImpl
import com.viaversion.viaversion.api.minecraft.chunks.DataPaletteImpl
import com.viaversion.viaversion.api.minecraft.chunks.PaletteType
import com.viaversion.viaversion.api.protocol.packet.Direction
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.api.type.Types
import com.viaversion.viaversion.api.type.types.chunk.ChunkType1_18
import com.viaversion.viaversion.api.type.types.chunk.ChunkType26_4
import com.viaversion.viaversion.connection.UserConnectionImpl
import com.viaversion.viaversion.exception.CancelException
import com.viaversion.viaversion.protocol.ProtocolManagerImpl
import com.viaversion.viaversion.protocols.v1_17_1to1_18.packet.ClientboundPackets1_18
import com.viaversion.viaversion.protocols.v1_18_2to1_19.Protocol1_18_2To1_19
import com.viaversion.viaversion.protocols.v1_18_2to1_19.packet.ClientboundPackets1_19
import com.viaversion.viaversion.protocols.v1_19_3to1_19_4.packet.ClientboundPackets1_19_4
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.util.UUID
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

    /** The bytes of a new objective with this style of its numbers from a server of [release], as they are handed on. */
    private fun objective(release: ProtocolVersion, style: CompoundTag): String {
        ViaTranslation.prepare(release.version)
        val user = UserConnectionImpl(EmbeddedChannel(), true)
        val steps = Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, release)!!.asReversed().map { it.protocol() }
        for (step in steps) step.init(user)
        val buffer = Unpooled.buffer()
        Types.STRING.write(buffer, "o")
        buffer.writeByte(0)
        Types.TRUSTED_TAG.write(buffer, StringTag("Obj"))
        Types.VAR_INT.writePrimitive(buffer, 0)
        buffer.writeBoolean(true)
        Types.VAR_INT.writePrimitive(buffer, 1)
        Types.TRUSTED_COMPOUND_TAG.write(buffer, style)
        val packet = PacketWrapper.create(steps.first().packetTypesProvider.unmappedClientboundType(State.PLAY, "SET_OBJECTIVE"), buffer, user)
        for (step in steps) {
            packet.resetReader()
            step.transform(Direction.CLIENTBOUND, State.PLAY, packet)
        }
        val out = Unpooled.buffer()
        packet.writeToBuffer(out)
        return out.toString(Charsets.ISO_8859_1)
    }

    /** The client has to cope with them: they are no ids of its own any more. */
    @Test
    fun `ids in the style of a number format stay those of the older server`() {
        fun hover(event: String, id: String) = CompoundTag().apply {
            put(event, CompoundTag().apply { putString("action", "show_item"); putString(id, "minecraft:chain") })
        }
        for ((release, style) in listOf(ProtocolVersion.v1_21_4 to hover("hoverEvent", "contents"), ProtocolVersion.v1_21_7 to hover("hover_event", "id"))) {
            assertTrue("minecraft:chain" in objective(release, style), release.name)
        }
    }

    @Test
    fun `releases are found by name`() {
        assertEquals(47, ViaTranslation.protocol("1.8.9"))
        assertEquals(47, ViaTranslation.protocol("1.8"))
        assertEquals(340, ViaTranslation.protocol("1.12.2"))
        assertEquals(765, ViaTranslation.protocol("1.20.4"))
        assertEquals(778, ViaTranslation.protocol("26.4"))
        for (name in listOf("1.7.10", "1.9.1", "nope", "")) assertNull(ViaTranslation.protocol(name), name)
    }

    /** data/core-pack-variants 5: temperate (model normal) and warm (model warm, coral texture). */
    @Test
    fun `zombie nautilus variants made up for a server before 1_21_11 are the core pack's`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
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
    fun `servers before 1_21_4 leave picking to the client`() {
        assertTrue(ViaTranslation.picksOnClient(47))
        assertTrue(ViaTranslation.picksOnClient(754))
        assertTrue(ViaTranslation.picksOnClient(768))
        assertFalse(ViaTranslation.picksOnClient(769))
        assertFalse(ViaTranslation.picksOnClient(777))
        assertFalse(ViaTranslation.picksOnClient(778))
    }

    @Test
    fun `the two-slot smithing table is known from 1_16 to 1_19_4`() {
        assertFalse(ViaTranslation.opensSmithingAsAnvil(578))
        assertTrue(ViaTranslation.opensSmithingAsAnvil(735))
        assertTrue(ViaTranslation.opensSmithingAsAnvil(762))
        assertFalse(ViaTranslation.opensSmithingAsAnvil(763))
        assertFalse(ViaTranslation.opensSmithingAsAnvil(778))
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

    /** ViaVersion ends the connection before the pipeline hears that the channel closed. */
    @Test
    fun `packets that waited until the server hung up are still translated`() {
        val received = ArrayList<Any>()
        val channel = EmbeddedChannel()
        channel.pipeline().addLast(object : ChannelInboundHandlerAdapter() {
            override fun channelInactive(context: ChannelHandlerContext) {
                context.fireChannelRead(packet(3, 0x80, 0x02))
                context.fireChannelInactive()
            }
        })
        channel.pipeline().addLast(PacketDecoder.NAME, object : ChannelInboundHandlerAdapter() {
            override fun channelRead(context: ChannelHandlerContext, message: Any) {
                received += message
            }
        })
        channel.pipeline().addLast(PacketEncoder.NAME, ChannelOutboundHandlerAdapter())
        val user = ViaTranslation.inject(channel, 774, null)
        channel.writeOutbound(handshake())
        user.protocolInfo.uuid = UUID(1L, 2L)
        Via.getManager().connectionManager.onLoginSuccess(user)
        assertTrue(user.has(ViaTranslation.Target::class.java))
        channel.close()
        channel.runPendingTasks()
        assertEquals(listOf(listOf(3, 0x80, 0x02), listOf(6, 2)), received.map { bytes(it as ArbitraryByteArray) })
        assertFalse(user.isActive)
        assertFalse(user.has(ViaTranslation.Target::class.java))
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

    /** The digging acknowledgement of a 1.18.2 server after the step to 1.19, null when it is dropped. */
    private fun acknowledge(state: Int, action: Int, successful: Boolean): PacketWrapper? {
        ViaTranslation.prepare(758)
        val buffer = Unpooled.buffer()
        Types.BLOCK_POSITION1_14.write(buffer, BlockPosition(11, 100, 2))
        Types.VAR_INT.writePrimitive(buffer, state)
        Types.VAR_INT.writePrimitive(buffer, action)
        buffer.writeBoolean(successful)
        val packet = PacketWrapper.create(ClientboundPackets1_18.BLOCK_BREAK_ACK, buffer, UserConnectionImpl(EmbeddedChannel(), true))
        try {
            Via.getManager().protocolManager.getProtocol(Protocol1_18_2To1_19::class.java)!!.transform(Direction.CLIENTBOUND, State.PLAY, packet)
        } catch (_: CancelException) {
            return null
        }
        return packet
    }

    private fun assertUpdate(state: Int, packet: PacketWrapper?) {
        assertNotNull(packet)
        assertEquals(ClientboundPackets1_19.BLOCK_UPDATE, packet.packetType)
        assertEquals(BlockPosition(11, 100, 2), packet.get(Types.BLOCK_POSITION1_14, 0))
        assertEquals(state, packet.get(Types.VAR_INT, 0))
        val out = Unpooled.buffer()
        packet.writeToBuffer(out)
        assertEquals(10, out.readableBytes()) // packet id, position, state
    }

    /** As a 1.16.5 server answers digging in its spawn protection. */
    @Test
    fun `digging an old server refuses puts the block back`() {
        assertUpdate(1, acknowledge(1, 0, false))
        assertUpdate(1, acknowledge(1, 2, true))
    }

    @Test
    fun `digging an old server accepts leaves air`() {
        assertUpdate(0, acknowledge(0, 2, true))
    }

    /** Loading registers the protocol's own packets, which fails on one that is already there. */
    @Test
    fun `the digging acknowledgement waits for the protocol that loads in the background`() {
        ViaTranslation.supports(47) // starts ViaVersion
        val manager = ProtocolManagerImpl()
        val protocol = Protocol1_18_2To1_19()
        val acknowledgement = ClientboundPackets1_18.BLOCK_BREAK_ACK
        var early: Boolean? = null
        manager.addMappingLoaderFuture(protocol.javaClass) {
            Thread.sleep(300)
            early = protocol.hasRegisteredClientbound(acknowledgement)
        }
        ViaTranslation.updateAcknowledgedDigging(manager, protocol)
        manager.completeMappingDataLoading(protocol.javaClass)
        assertEquals(false, early)
        assertTrue(protocol.hasRegisteredClientbound(acknowledgement))
    }

    private fun sign(vararg lines: String): CompoundTag {
        val tag = CompoundTag()
        tag.putString("id", "minecraft:sign")
        for ((index, line) in lines.withIndex()) tag.putString("Text${index + 1}", line)
        return tag
    }

    private fun lines(sign: CompoundTag) = sign.getCompoundTag("front_text")!!.getListTag("messages")!!.map { line ->
        if (line !is CompoundTag) return@map (line as StringTag).value
        line.getString("text")!! + line.getListTag("extra")?.joinToString("") { (it as StringTag).value }.orEmpty()
    }

    /** Takes [packet] of a 1.19.4 server through each step up to this client. */
    private fun translate(user: UserConnection, packet: PacketWrapper) {
        for (entry in Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, ProtocolVersion.v1_19_4)!!.asReversed()) {
            packet.resetReader()
            entry.protocol().transform(Direction.CLIENTBOUND, State.PLAY, packet)
        }
        packet.resetReader()
    }

    private fun user(): UserConnection {
        ViaTranslation.prepare(762)
        val user = UserConnectionImpl(EmbeddedChannel(), true)
        for (entry in Via.getManager().protocolManager.getProtocolPath(ViaTranslation.CLIENT, ProtocolVersion.v1_19_4)!!.asReversed()) {
            entry.protocol().init(user)
            val tracker = user.getEntityTracker<EntityTracker>(entry.protocol().javaClass) ?: continue
            tracker.setCurrentWorldSectionHeight(1)
            tracker.setBiomesSent(1)
        }
        return user
    }

    /** Commands leave lines out; the server then stores and sends `null` for them. */
    @Test
    fun `lines behind one that an old server's sign never got keep their place`() {
        val user = user()
        val buffer = Unpooled.buffer()
        Types.BLOCK_POSITION1_14.write(buffer, BlockPosition(0, 5, 4))
        Types.VAR_INT.writePrimitive(buffer, 7)
        Types.NAMED_COMPOUND_TAG.write(buffer, sign("null", "{\"text\":\"two\"}", "null", "{\"text\":\"four\"}"))
        val packet = PacketWrapper.create(ClientboundPackets1_19_4.BLOCK_ENTITY_DATA, buffer, user)
        translate(user, packet)
        packet.read(Types.BLOCK_POSITION1_14)
        packet.read(Types.VAR_INT)
        assertEquals(listOf("", "two", "", "four"), lines(packet.read(Types.TRUSTED_COMPOUND_TAG)!!))
    }

    @Test
    fun `lines of an old server's signs in a chunk keep their place`() {
        val user = user()
        val section = ChunkSectionImpl()
        for ((type, size) in listOf(PaletteType.BLOCKS to ChunkSection.SIZE, PaletteType.BIOMES to ChunkSection.BIOME_SIZE)) section.addPalette(type, DataPaletteImpl(size).apply { addId(0) })
        val signs = listOf<BlockEntity>(BlockEntityImpl(0, 5, 7, sign("{\"text\":\"one\"}", "null", "{\"text\":\"three\"}", "null")), BlockEntityImpl(1, 5, 7, sign("null", "null", "null", "null")), BlockEntityImpl(2, 5, 1, null))
        val type = ChunkType1_18(1, 15, 1)
        val buffer = Unpooled.buffer()
        type.write(buffer, Chunk1_18(3, -2, arrayOf(section), CompoundTag(), signs))
        buffer.writeBoolean(true) // trust edges
        repeat(4) { Types.LONG_ARRAY_PRIMITIVE.write(buffer, LongArray(0)) }
        repeat(2) { Types.VAR_INT.writePrimitive(buffer, 0) }
        val packet = PacketWrapper.create(ClientboundPackets1_19_4.LEVEL_CHUNK_WITH_LIGHT, buffer, user)
        translate(user, packet)
        val chunk = packet.read(ChunkType26_4(1, 15, 1))
        assertEquals(3, chunk.x)
        assertEquals(-2, chunk.z)
        assertEquals(listOf(listOf("one", "", "three", ""), listOf("", "", "", "")), chunk.blockEntities().take(2).map { lines(it.tag()!!) })
        assertEquals(3, chunk.blockEntities().size)
    }
}
