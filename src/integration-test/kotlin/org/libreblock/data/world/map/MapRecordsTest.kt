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

package org.libreblock.data.world.map

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.dimension.Dimension
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.packets.s2c.play.RespawnS2CP
import org.libreblock.protocol.packets.s2c.play.map.MapS2CP
import java.util.UUID
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["map"])
class MapRecordsTest {

    @Test
    fun `create record and ignore later scale and locked`() {
        val session = session()
        val textures = session.world.maps.textures

        // id 7, scale 2, locked true, no decorations, patch 1x1 at (5,6) data [4]
        val first = read(session, "07 02 01 00 01 01 05 06 01 04", ::MapS2CP)
        first.handle(session)

        val record = session.world.maps[7]
        assertNotNull(record)
        assertEquals(record!!.scale.toInt(), 2)
        assertTrue(record.locked)
        assertEquals(record.colors[5 + 128 * 6], 4.toByte()) // index 773
        for (i in record.colors.indices) {
            if (i != 773) assertEquals(record.colors[i], 0.toByte())
        }
        assertTrue(textures[7]!!.dirty)
        textures.extract(7, record)

        // second packet with scale 0, unlocked: record keeps scale 2, locked
        val second = read(session, "07 00 00 00 00", ::MapS2CP)
        second.handle(session)
        assertSame(session.world.maps[7], record)
        assertEquals(record.scale.toInt(), 2)
        assertTrue(record.locked)
        assertTrue(textures[7]!!.dirty)
    }

    @Test
    fun `patch wrap and out of bounds handling error`() {
        val session = session()
        val textures = session.world.maps.textures

        // patch 2x1 at (127, 0) data [4, 5] -> index 127 = 4, index 128 = 5
        read(session, "01 00 00 00 02 01 7F 00 02 04 05", ::MapS2CP).handle(session)
        val record = session.world.maps[1]!!
        assertEquals(record.colors[127], 4.toByte())
        assertEquals(record.colors[128], 5.toByte())
        assertTrue(textures[1]!!.dirty)
        textures.extract(1, record)

        // patch 2x1 at (127, 127) data [4, 5] -> index 16383 = 4, then handling error; flag not set
        val oob = read(session, "01 00 00 00 02 01 7F 7F 02 04 05", ::MapS2CP)
        assertThrows(IndexOutOfBoundsException::class.java) { oob.handle(session) }
        assertEquals(record.colors[16383], 4.toByte())
        assertFalse(textures[1]!!.dirty)
    }

    @Test
    fun `short patch writes in column-outer order before handling error`() {
        val session = session()

        // id 2, decorations present with 1 player, patch 2x2 at (0,0) data [1,2,3]
        val packet = read(session, "02 01 01 01 01 00 00 00 00 00 02 02 00 00 03 01 02 03", ::MapS2CP)
        assertThrows(IndexOutOfBoundsException::class.java) { packet.handle(session) }

        val record = session.world.maps[2]!!
        assertEquals(record.decorations.size, 1)
        assertEquals(record.colors[0], 1.toByte())
        assertEquals(record.colors[128], 3.toByte())
        assertEquals(record.colors[1], 2.toByte())
        assertEquals(record.colors[129], 0.toByte())
        assertNull(session.world.maps.textures[2])
    }

    @Test
    fun `extra patch bytes ignored and zero rows or empty packet still flag`() {
        val session = session()
        val textures = session.world.maps.textures

        // extra bytes after 1x1
        read(session, "03 00 00 00 01 01 00 00 03 07 08 09", ::MapS2CP).handle(session)
        val record = session.world.maps[3]!!
        assertEquals(record.colors[0], 7.toByte())
        assertEquals(record.colors[1], 0.toByte())
        textures.extract(3, record)

        // columns > 0 with rows 0
        read(session, "03 00 00 00 02 00 00 00 00", ::MapS2CP).handle(session)
        assertTrue(textures[3]!!.dirty)
        assertEquals(record.colors.count { it != 0.toByte() }, 1)

        // no decorations, no patch creates record and flags
        read(session, "04 00 00 00 00", ::MapS2CP).handle(session)
        assertNotNull(session.world.maps[4])
        assertTrue(textures[4]!!.dirty)
    }

    @Test
    fun `decorations kept when absent and replaced when present including empty`() {
        val session = session()
        // two decorations at same position (0,0): player and frame
        read(session, "05 00 00 01 02 00 00 00 13 00 01 00 00 FF 00 00", ::MapS2CP).handle(session)
        val record = session.world.maps[5]!!
        assertEquals(record.decorations.size, 2)
        assertEquals(record.decorations[0].type, MapPinTypes.PLAYER)
        assertEquals(record.decorations[0].rotation, 3)
        assertEquals(record.decorations[0].angleDegrees, 67.5f, 1e-5f)
        assertEquals(record.decorations[1].type, MapPinTypes.FRAME)
        assertEquals(record.decorations[1].rotation, 15)

        // decorations absent -> kept
        read(session, "05 00 00 00 00", ::MapS2CP).handle(session)
        assertEquals(record.decorations.size, 2)

        // decorations present, empty -> cleared
        read(session, "05 00 00 01 00 00", ::MapS2CP).handle(session)
        assertTrue(record.decorations.isEmpty())
    }

    @Test
    fun `decoration centre and decode errors`() {
        val pin = MapPin(MapPinTypes.FRAME, (-128).toByte(), 127.toByte(), 0)
        assertEquals(pin.centerX, 0.0f, 1e-5f)
        assertEquals(pin.centerY, 127.5f, 1e-5f)

        val session = session()
        // negative patch length (-1 = FF FF FF FF 0F)
        readError(session, "00 00 00 00 01 01 00 00 FF FF FF FF 0F", ::MapS2CP)
        // too-large patch length (10 bytes promised, 1 available)
        readError(session, "00 00 00 00 01 01 00 00 0A 01", ::MapS2CP)
    }

    @Test
    fun `map table survives respawn but clears on login and reconfigure`() {
        val session = session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session.registries.dimension.add(1, Dimension(minecraft("the_nether"), DimensionProperties(minY = 0, height = 256)))
        read(session, "07 01 00 00 01 01 00 00 01 04", ::MapS2CP).handle(session)
        val original = session.world.maps[7]!!

        // respawn into another dimension keeps same record
        val nether = "14 6D 69 6E 65 63 72 61 66 74 3A 74 68 65 5F 6E 65 74 68 65 72"
        read(session, "01 $nether 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(session)
        assertSame(session.world.maps[7], original)

        // login clears map records
        val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"
        read(session, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(session)
        assertNull(session.world.maps[7])

        // reconfiguration clears both map records and textures
        read(session, "07 00 00 00 00", ::MapS2CP).handle(session)
        assertNotNull(session.world.maps[7])
        assertNotNull(session.world.maps.textures[7])
        read(session, "", ::ReconfigureS2CP).handle(session)
        assertNull(session.world.maps[7])
        assertNull(session.world.maps.textures[7])
    }
}
