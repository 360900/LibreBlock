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
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.packets.s2c.play.RespawnS2CP
import org.libreblock.protocol.packets.s2c.play.map.MapS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.ByteBuffer
import java.util.UUID

@Test(groups = ["map"])
class MapTexturesTest {

    @Test
    fun `palette spec test vectors`() {
        for (v in 0..3) assertEquals(MapColors.argb(v.toByte()), 0x00000000)
        assertEquals(MapColors.argb(4.toByte()), 0xFF597D27.toInt())
        assertEquals(MapColors.argb(5.toByte()), 0xFF6D9930.toInt())
        assertEquals(MapColors.argb(6.toByte()), 0xFF7FB238.toInt())
        assertEquals(MapColors.argb(7.toByte()), 0xFF435E1D.toInt())

        assertEquals(MapColors.argb(48.toByte()), 0xFF2D2DB4.toInt())
        assertEquals(MapColors.argb(49.toByte()), 0xFF3737DC.toInt())
        assertEquals(MapColors.argb(50.toByte()), 0xFF4040FF.toInt())
        assertEquals(MapColors.argb(51.toByte()), 0xFF212187.toInt())

        assertEquals(MapColors.argb(34.toByte()), 0xFFFFFFFF.toInt())
        assertEquals(MapColors.argb(61.toByte()), 0xFFBA6D2C.toInt())
        assertEquals(MapColors.argb(107.toByte()), 0xFF36281B.toInt())
        assertEquals(MapColors.argb((-9).toByte()), 0xFF43584F.toInt()) // unsigned 247

        for (v in 248..255) assertEquals(MapColors.argb(v.toByte()), 0x00000000)

        // verify RGBA byte order in fillRgba
        val colors = ByteArray(MapRecord.PIXEL_COUNT)
        colors[0] = 4.toByte() // 0xFF597D27 -> R=0x59, G=0x7D, B=0x27, A=0xFF
        colors[1] = 0.toByte() // 0x00000000
        val buf = ByteBuffer.allocate(MapRecord.PIXEL_COUNT * 4)
        MapColors.fillRgba(colors, buf)
        assertEquals(buf[0], 0x59.toByte())
        assertEquals(buf[1], 0x7D.toByte())
        assertEquals(buf[2], 0x27.toByte())
        assertEquals(buf[3], 0xFF.toByte())
        assertEquals(buf[4], 0.toByte())
        assertEquals(buf[7], 0.toByte())
    }

    @Test
    fun `texture id formatting including negative ids`() {
        val manager = MapTextureManager()
        assertEquals(manager.getOrCreate(7).textureId.toString(), "minecraft:map/7")
        assertEquals(manager.getOrCreate(0).textureId.toString(), "minecraft:map/0")
        assertEquals(manager.getOrCreate(-5).textureId.toString(), "minecraft:map/-5")
    }

    @Test
    fun `packet creates entry without upload and extraction uploads once per change`() {
        val session = session()
        var backendUploads = 0
        session.world.maps.textures.backend = object : MapTextureBackend {
            override fun upload(entry: MapTextureEntry, record: MapRecord) {
                backendUploads++
            }
            override fun freeAll() = Unit
        }

        // packet received, never drawn
        read(session, "07 00 00 00 01 01 00 00 01 04", ::MapS2CP).handle(session)
        val entry = session.world.maps.textures[7]
        assertNotNull(entry)
        assertTrue(entry!!.dirty)
        assertEquals(backendUploads, 0)

        // draw twice with no packet between -> uploaded once
        val record = session.world.maps[7]!!
        session.world.maps.textures.extract(7, record)
        assertFalse(entry.dirty)
        assertEquals(backendUploads, 1)

        session.world.maps.textures.extract(7, record)
        assertEquals(backendUploads, 1)

        // new packet flags again -> next extract re-uploads
        read(session, "07 00 00 00 01 01 01 00 01 05", ::MapS2CP).handle(session)
        assertTrue(entry.dirty)
        assertEquals(backendUploads, 1)
        session.world.maps.textures.extract(7, record)
        assertEquals(backendUploads, 2)
    }

    @Test
    fun `a patch arriving during an upload flags the map again`() {
        val session = session()
        var uploads = 0
        session.world.maps.textures.backend = object : MapTextureBackend {
            override fun upload(entry: MapTextureEntry, record: MapRecord) {
                if (uploads++ == 0) read(session, "07 00 00 00 01 01 01 00 01 05", ::MapS2CP).handle(session)
            }
            override fun freeAll() = Unit
        }
        read(session, "07 00 00 00 01 01 00 00 01 04", ::MapS2CP).handle(session)
        val record = session.world.maps[7]!!

        session.world.maps.textures.extract(7, record)
        assertTrue(session.world.maps.textures[7]!!.dirty)
        session.world.maps.textures.extract(7, record)
        assertEquals(uploads, 2)
    }

    @Test
    fun `respawn keeps texture clean and reconfiguration frees entries`() {
        val session = session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session.registries.dimension.add(1, Dimension(minecraft("the_nether"), DimensionProperties(minY = 0, height = 256)))

        var freeCalls = 0
        var uploads = 0
        session.world.maps.textures.backend = object : MapTextureBackend {
            override fun upload(entry: MapTextureEntry, record: MapRecord) { uploads++ }
            override fun freeAll() { freeCalls++ }
        }

        read(session, "07 00 00 00 01 01 00 00 01 04", ::MapS2CP).handle(session)
        val record = session.world.maps[7]!!
        val entry = session.world.maps.textures.extract(7, record)
        assertEquals(uploads, 1)

        // respawn into another dimension: same record, texture NOT re-uploaded
        val nether = "14 6D 69 6E 65 63 72 61 66 74 3A 74 68 65 5F 6E 65 74 68 65 72"
        read(session, "01 $nether 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(session)
        assertSame(session.world.maps[7], record)
        session.world.maps.textures.extract(7, session.world.maps[7]!!)
        assertEquals(uploads, 1)
        assertEquals(freeCalls, 0)

        // reconfiguration -> empties map table and frees entries
        read(session, "", ::ReconfigureS2CP).handle(session)
        assertNull(session.world.maps[7])
        assertNull(session.world.maps.textures[7])
        assertEquals(freeCalls, 1)

        // login -> packet for id 7 -> new record and new entry, uploaded on next draw
        val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"
        read(session, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(session)
        read(session, "07 00 00 00 01 01 00 00 01 06", ::MapS2CP).handle(session)
        val newRecord = session.world.maps[7]!!
        val newEntry = session.world.maps.textures[7]!!
        assertNotSame(newRecord, record)
        assertNotSame(newEntry, entry)
        assertEquals(uploads, 1)
        assertTrue(newEntry.dirty)
        session.world.maps.textures.extract(7, newRecord)
        assertEquals(uploads, 2)
    }
}
