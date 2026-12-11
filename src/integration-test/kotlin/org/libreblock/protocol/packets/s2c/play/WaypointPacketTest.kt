/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.i.Vec3i
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.network.network.client.netty.exceptions.ciritical.CriticalNetworkException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readBytes
import org.libreblock.protocol.packets.s2c.play.world.WaypointS2CP
import org.libreblock.protocol.packets.s2c.play.world.WaypointS2CP.Data
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.annotations.Test
import java.util.UUID

/** Spec world/waypoints, Packet intake and tracked state. */
@Test(groups = ["protocol"])
class WaypointPacketTest {

    private fun body(operation: Int, identity: Any, style: String, color: IntArray?, type: Int, write: OutByteBuffer.() -> Unit = {}) = OutByteBuffer().apply {
        writeVarInt(operation)
        writeBoolean(identity is UUID)
        if (identity is UUID) writeUUID(identity) else writeString(identity as String)
        writeString(style)
        writeBoolean(color != null)
        color?.forEach { writeByte(it) }
        writeVarInt(type)
        write()
    }.toArray()

    private fun PlaySession.handle(body: ByteArray) = readBytes(this, body, ::WaypointS2CP).apply { handle(this@handle) }

    private fun position(x: Int, y: Int, z: Int): OutByteBuffer.() -> Unit = { writeVarInt(x); writeVarInt(y); writeVarInt(z) }
    private fun chunk(x: Int, z: Int): OutByteBuffer.() -> Unit = { writeVarInt(x); writeVarInt(z) }

    fun `track position waypoint`() {
        val packet = read(createSession(), "00 00 04 68 6F 6D 65 11 6D 69 6E 65 63 72 61 66 74 3A 64 65 66 61 75 6C 74 01 10 20 30 01 0A 40 FB FF FF FF 0F", ::WaypointS2CP)
        assertEquals(packet.operation, WaypointS2CP.TRACK)
        assertEquals(packet.identifier, "home")
        assertEquals(packet.iconStyle, minecraft("default"))
        assertEquals(packet.color, 0xFF102030.toInt())
        assertEquals(packet.data, Data.Position(Vec3i(10, 64, -5)))
    }

    fun `update keeps icon, mismatched type ignored, track replaces`() {
        val session = createSession()
        session.handle(body(0, "home", "minecraft:default", intArrayOf(16, 32, 48), 1, position(10, 64, -5)))
        val stored = session.waypoints["home"]!!
        assertEquals(stored.data, Data.Position(Vec3i(10, 64, -5)))
        assertEquals(stored.style, minecraft("default"))
        assertEquals(stored.color, 0xFF102030.toInt())

        session.handle(body(2, "home", "minecraft:bowtie", intArrayOf(255, 0, 0), 1, position(20, 64, 0)))
        session.waypoints["home"]!!.let {
            assertEquals(it.data, Data.Position(Vec3i(20, 64, 0)))
            assertEquals(it.style, minecraft("default"))
            assertEquals(it.color, 0xFF102030.toInt())
        }

        session.handle(body(2, "home", "minecraft:default", null, 2, chunk(1, 0)))
        assertEquals(session.waypoints["home"]!!.data, Data.Position(Vec3i(20, 64, 0)))

        session.handle(body(0, "home", "minecraft:bowtie", null, 2, chunk(1, 0)))
        session.waypoints["home"]!!.let {
            assertEquals(it.data, Data.Chunk(Vec2i(1, 0)))
            assertEquals(it.style, minecraft("bowtie"))
            assertNull(it.color)
            assertEquals(HudSpec.fallbackColor(HudSpec.waypointHash(it.identity)), 0xFF2DE6D2.toInt())
        }
    }

    fun `operation wraps modulo 3`() {
        val session = createSession()
        assertEquals(readBytes(session, body(3, "a", "minecraft:default", null, 0), ::WaypointS2CP).operation, WaypointS2CP.TRACK)
        assertEquals(readBytes(session, body(-1, "a", "minecraft:default", null, 0), ::WaypointS2CP).operation, WaypointS2CP.UPDATE)
        assertEquals(readBytes(session, body(-2, "a", "minecraft:default", null, 0), ::WaypointS2CP).operation, WaypointS2CP.UNTRACK)
    }

    fun `waypoint type outside 0 to 3 disconnects`() {
        val session = createSession()
        for (type in intArrayOf(4, -1)) {
            assertThrows(CriticalNetworkException::class.java) { WaypointS2CP(PlayInByteBuffer(body(0, "a", "minecraft:default", null, type), session)) }
        }
    }

    fun `invalid style or truncated buffer fails decoding`() {
        val session = createSession()
        assertThrows(Throwable::class.java) { WaypointS2CP(PlayInByteBuffer(body(0, "a", "minecraft:Default", null, 0), session)) }
        val truncated = body(0, "a", "minecraft:default", null, 1, position(1, 2, 3))
        assertThrows(Throwable::class.java) { WaypointS2CP(PlayInByteBuffer(truncated.copyOf(truncated.size - 1), session)) }
    }

    fun `identities, untrack and empty kind`() {
        val session = createSession()
        val uuid = UUID(1, 2)
        val azimuth: OutByteBuffer.() -> Unit = { writeFloat(1.5f) }
        session.handle(body(0, uuid, "minecraft:default", null, 3, azimuth))
        session.handle(body(0, uuid.toString(), "minecraft:default", null, 3, azimuth))
        assertEquals(session.waypoints.values().size, 2)
        session.handle(body(1, uuid, "minecraft:default", null, 0))
        assertNull(session.waypoints[uuid])
        session.handle(body(1, "absent", "minecraft:default", null, 0))
        assertEquals(session.waypoints[uuid.toString()]!!.data, Data.Azimuth(1.5f))

        session.handle(body(2, "absent", "minecraft:default", null, 3, azimuth))
        assertNull(session.waypoints["absent"])

        session.handle(body(0, "empty", "minecraft:default", null, 0))
        session.handle(body(2, "empty", "minecraft:default", null, 0))
        assertEquals(session.waypoints["empty"]!!.data, Data.Empty)
        session.handle(body(2, "empty", "minecraft:default", null, 3, azimuth))
        assertEquals(session.waypoints["empty"]!!.data, Data.Empty)
    }

    fun `headwear default attribute modifier`() {
        val registries = createSession().registries
        val modifiers = minecraft("attribute_modifiers")
        for (name in listOf("carved_pumpkin", "skeleton_skull", "wither_skeleton_skull", "player_head", "zombie_head", "creeper_head", "dragon_head", "piglin_head")) {
            val modifier = (ItemDefaults.of(registries.item[minecraft(name)]!!, registries)[modifiers] as List<*>).single() as Map<*, *>
            assertEquals(modifier["attribute"], registries.attribute.getId(minecraft("waypoint_transmit_range")))
            assertEquals(modifier["id"], "minecraft:waypoint_transmit_range_hide")
            assertEquals(modifier["amount"], -1.0)
            assertEquals(modifier["operation"], 2)
            assertEquals(modifier["slot"], 7)
            assertEquals(modifier["display_type"], 1)
        }
        assertEquals(ItemDefaults.of(registries.item[minecraft("pumpkin")]!!, registries)[modifiers], emptyList<Any>())
    }
}
