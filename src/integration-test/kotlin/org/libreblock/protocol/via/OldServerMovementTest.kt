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

import com.viaversion.viaversion.api.protocol.packet.ClientboundPacketType
import com.viaversion.viaversion.api.protocol.packet.ServerboundPacketType
import com.viaversion.viaversion.api.protocol.packet.State
import com.viaversion.viaversion.api.type.Types
import com.viaversion.viaversion.protocols.v1_12_2to1_13.packet.ClientboundPackets1_13
import com.viaversion.viaversion.protocols.v1_12_2to1_13.packet.ServerboundPackets1_13
import com.viaversion.viaversion.protocols.v1_13_2to1_14.packet.ClientboundPackets1_14
import com.viaversion.viaversion.protocols.v1_13_2to1_14.packet.ServerboundPackets1_14
import com.viaversion.viaversion.protocols.v1_17_1to1_18.packet.ClientboundPackets1_18
import com.viaversion.viaversion.protocols.v1_18_2to1_19.packet.ClientboundPackets1_19
import com.viaversion.viaversion.protocols.v1_20_3to1_20_5.packet.ServerboundPackets1_20_5
import com.viaversion.viaversion.protocols.v1_20_5to1_21.packet.ClientboundPackets1_21
import com.viaversion.viaversion.protocols.v1_21to1_21_2.packet.ClientboundPackets1_21_2
import com.viaversion.viaversion.protocols.v1_21to1_21_2.packet.ServerboundPackets1_21_2
import com.viaversion.viaversion.protocols.v1_9_1to1_9_3.packet.ClientboundPackets1_9_3
import com.viaversion.viaversion.protocols.v1_9_1to1_9_3.packet.ServerboundPackets1_9_3
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.channel.ChannelOutboundHandlerAdapter
import io.netty.channel.embedded.EmbeddedChannel
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.RelativeMoveS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Movement on its whole way between this client and older servers, on both sides of the releases that changed it. */
@Test(groups = ["network"])
class OldServerMovementTest {
    private val release by lazy { Versions["26.4"]!! }
    private val bed = BlockPosition(0, 64, 0)

    private class Pipe(val channel: EmbeddedChannel, val received: ArrayList<ByteArray>)

    private fun ByteArray.message() = ArbitraryByteArray(0, size, this)

    private fun pipe(protocol: Int): Pipe {
        ViaTranslation.prepare(protocol)
        val received = ArrayList<ByteArray>()
        val channel = EmbeddedChannel()
        channel.pipeline().addLast(PacketDecoder.NAME, object : ChannelInboundHandlerAdapter() {
            override fun channelRead(context: ChannelHandlerContext, message: Any) {
                if (message is ArbitraryByteArray) received += message.array.copyOfRange(message.offset, message.offset + message.size)
            }
        })
        channel.pipeline().addLast(PacketEncoder.NAME, ChannelOutboundHandlerAdapter())
        val user = ViaTranslation.inject(channel, protocol, null)
        val handshake = OutByteBuffer()
        handshake.writeVarInt(0)
        HandshakeC2SP("127.0.0.1", 25565, HandshakeC2SP.Actions.PLAY, release.protocolId).write(handshake)
        channel.writeOutbound(handshake.toArray().message())
        while (channel.readOutbound<Any>() != null) Unit
        user.protocolInfo.setState(State.PLAY)
        for (tracker in user.entityTrackers) tracker.setClientEntityId(1) // what the join tells it
        return Pipe(channel, received)
    }

    private fun session(protocol: Int) = world().apply { (connection as TestNetwork).serverProtocol = protocol }

    /** What the server of [pipe] reads of everything the client sent: sprint and sneak commands with their start or stop, and moves. */
    private fun PlaySession.sent(pipe: Pipe, command: ServerboundPacketType, vararg moves: ServerboundPacketType): List<String> {
        val names = ArrayList<String>()
        for (packet in packets()) {
            val buffer = PlayOutByteBuffer(this)
            buffer.writeVarInt(release.c2s[ProtocolStates.PLAY, DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]])
            (packet as PlayC2SPacket).write(buffer)
            pipe.channel.writeAndFlush(buffer.toArray().message()).cause()?.let { throw it }
            while (true) {
                val sent = pipe.channel.readOutbound<ArbitraryByteArray>() ?: break
                val read = Unpooled.wrappedBuffer(sent.array, sent.offset, sent.size)
                when (Types.VAR_INT.readPrimitive(read)) {
                    command.id -> {
                        Types.VAR_INT.readPrimitive(read) // entity
                        names += COMMANDS[Types.VAR_INT.readPrimitive(read)] ?: "other command"
                    }

                    in moves.map { it.id } -> names += "move"
                }
            }
        }
        return names
    }

    private fun sneaking(protocol: Int, sprinting: Boolean, command: ServerboundPacketType, vararg moves: ServerboundPacketType): List<String> {
        val session = session(protocol)
        val pipe = pipe(protocol)
        val player = session.spawn(velocity = Vec3d(0.0, -0.0784, if (sprinting) 0.1532167 else 0.0), onGround = true, input = PlayerMovementInput(forward = sprinting, sprint = sprinting))
        player.tick(3)
        session.sent(pipe, command, *moves)
        player.input = PlayerMovementInput(forward = true, sprint = true, sneak = true)
        player.tick(1)
        return session.sent(pipe, command, *moves)
    }

    fun `a server before 1_14 reads the end of a sprint, then sneaking, then the move`() {
        fun old(sprinting: Boolean) = listOf(
            sneaking(110, sprinting, ServerboundPackets1_9_3.PLAYER_COMMAND, ServerboundPackets1_9_3.MOVE_PLAYER_POS, ServerboundPackets1_9_3.MOVE_PLAYER_POS_ROT),
            sneaking(316, sprinting, ServerboundPackets1_9_3.PLAYER_COMMAND, ServerboundPackets1_9_3.MOVE_PLAYER_POS, ServerboundPackets1_9_3.MOVE_PLAYER_POS_ROT),
            sneaking(404, sprinting, ServerboundPackets1_13.PLAYER_COMMAND, ServerboundPackets1_13.MOVE_PLAYER_POS, ServerboundPackets1_13.MOVE_PLAYER_POS_ROT),
        )
        for (sent in old(true)) assertEquals(sent, listOf("stop sprinting", "start sneaking", "move"))
        for (sent in old(false)) assertEquals(sent, listOf("start sneaking", "move"))
        assertEquals(sneaking(477, true, ServerboundPackets1_14.PLAYER_COMMAND, ServerboundPackets1_14.MOVE_PLAYER_POS, ServerboundPackets1_14.MOVE_PLAYER_POS_ROT), listOf("start sneaking", "move"))
    }

    fun `a server before 1_21_2 reads the start of a sprint before the sneak key of the same tick`() {
        val old = sneaking(767, false, ServerboundPackets1_20_5.PLAYER_COMMAND, ServerboundPackets1_20_5.MOVE_PLAYER_POS, ServerboundPackets1_20_5.MOVE_PLAYER_POS_ROT)
        assertEquals(old, listOf("start sprinting", "start sneaking", "move"))
        val new = sneaking(768, false, ServerboundPackets1_21_2.PLAYER_COMMAND, ServerboundPackets1_21_2.MOVE_PLAYER_POS, ServerboundPackets1_21_2.MOVE_PLAYER_POS_ROT)
        assertEquals(new, listOf("start sneaking", "start sprinting", "move"))
    }

    /** What the client reads of a packet [type] of the server of [protocol]. */
    private fun PlaySession.arrives(protocol: Int, type: ClientboundPacketType, write: ByteBuf.() -> Unit): PlayInByteBuffer {
        val pipe = pipe(protocol)
        val buffer = Unpooled.buffer()
        Types.VAR_INT.writePrimitive(buffer, type.id)
        buffer.write()
        pipe.channel.writeInbound(ByteBufUtil.getBytes(buffer).message())
        return PlayInByteBuffer(pipe.received.single(), this).apply { readVarInt() }
    }

    /** A place as servers of the releases used here send it. */
    private fun PlaySession.place(protocol: Int, type: ClientboundPacketType, position: Vec3d, flags: Int) = PositionRotationS2CP(arrives(protocol, type) {
        if (protocol >= 768) Types.VAR_INT.writePrimitive(this, 1)
        writeDouble(position.x); writeDouble(position.y); writeDouble(position.z)
        if (protocol >= 768) repeat(3) { writeDouble(0.0) }
        writeFloat(0.0f); writeFloat(0.0f)
        if (protocol >= 768) writeInt(flags) else writeByte(flags)
        if (protocol < 768) Types.VAR_INT.writePrimitive(this, 1)
    }).handle(this)

    private fun sleeper(protocol: Int): LocalPlayerEntity {
        val session = session(protocol)
        with(session) {
            this[0, 64, 0] = state("red_bed").with("part", "head")!!.with("facing", "north")!!
            this[0, 64, 1] = state("red_bed").with("part", "foot")!!.with("facing", "north")!!
        }
        val player = session.spawn()
        player.data[Entity.POSE_DATA] = Poses.SLEEPING
        player.data[LivingEntity.BED_POSITION_DATA] = bed
        return player
    }

    /** The places are those recorded on 1.9.4 and 1.11.2, moved to this bed. */
    fun `a server before 1_14 wakes by its own place and not by a command's`() {
        fun asleep(protocol: Int, type: ClientboundPacketType, y: Double, flags: Int): Boolean {
            val player = sleeper(protocol)
            player.session.place(protocol, type, Vec3d(-0.5, y, 0.5), flags)
            assertEquals(player.physics.position, Vec3d(-0.5, y, 0.5))
            return player.isSleeping
        }
        val own = 64.1f.toDouble()
        for ((protocol, type) in listOf(110 to ClientboundPackets1_9_3.PLAYER_POSITION, 316 to ClientboundPackets1_9_3.PLAYER_POSITION, 404 to ClientboundPackets1_13.PLAYER_POSITION)) {
            assertEquals(listOf(asleep(protocol, type, own, 0), asleep(protocol, type, 64.1, 0x18), asleep(protocol, type, 64.1, 0)), listOf(false, true, true), "$protocol")
        }
        assertEquals(asleep(477, ClientboundPackets1_14.PLAYER_POSITION, own, 0), true)
    }

    private fun PlaySession.boat(position: Vec3d): Entity {
        if (registries.entityType[minecraft("oak_boat")] == null) registries.parent = CreativeTestUtil.vanilla
        val boat = registries.entityType[minecraft("oak_boat")]!!.build(this, position, EntityRotation.EMPTY, EntityData(this), null)!!
        boat.init()
        world.entities.add(50, null, boat)
        boat._id = 50
        return boat
    }

    fun `a server before 1_21_2 places a rider`() {
        fun placed(protocol: Int, type: ClientboundPacketType): Boolean {
            val session = session(protocol)
            val player = session.spawn()
            player.attachment.mount(session.boat(Vec3d(0.5, 64.0, 0.5)))
            session.place(protocol, type, Vec3d(4.5, 70.0, 4.5), 0)
            return player.physics.position == Vec3d(4.5, 70.0, 4.5)
        }
        assertEquals(placed(767, ClientboundPackets1_21.PLAYER_POSITION), true)
        assertEquals(placed(768, ClientboundPackets1_21_2.PLAYER_POSITION), false)
    }

    fun `a server before 1_19 counts moves from places rounded down`() {
        fun moved(protocol: Int, type: ClientboundPacketType): Double {
            val session = session(protocol)
            val boat = session.boat(Vec3d(0.5, 70.0 + 0.6 / 4096.0, 0.5))
            RelativeMoveS2CP(session.arrives(protocol, type) { Types.VAR_INT.writePrimitive(this, 50); writeShort(0); writeShort(-8); writeShort(0); writeBoolean(false) }).handle(session)
            return (boat.positionBase.y - 70.0) * 4096.0
        }
        assertEquals(moved(758, ClientboundPackets1_18.MOVE_ENTITY_POS), -8.0)
        assertEquals(moved(759, ClientboundPackets1_19.MOVE_ENTITY_POS), -7.0)
    }

    private companion object {
        val COMMANDS = mapOf(0 to "start sneaking", 1 to "stop sneaking", 3 to "start sprinting", 4 to "stop sprinting")
    }
}
