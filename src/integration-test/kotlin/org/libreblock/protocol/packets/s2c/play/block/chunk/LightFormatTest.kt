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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.chunk.light.engine.LightStorage
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.repeat
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.block.chunk.light.ChunkLightS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["chunk-format"])
class LightFormatTest {
    private val session by lazy { ChunkFormatTestUtil.session() }

    private fun parse(data: ByteArray) = LightData.read(ChunkFormatTestUtil.buffer(session, data))

    private fun layer(value: Byte, cell: Int): Int {
        return if (cell and 1 == 0) value.toInt() and 0x0F else (value.toInt() shr 4) and 0x0F
    }

    fun `chunk packet hand-off`() {
        val data = concat(
            bytes("04 00 00 00 02"), // sky mask: bit 25
            bytes("00"),
            bytes("00"),
            bytes("01 03"), // empty block: bits 0 and 1
            bytes("01 80 10"),
            repeat("FF", 2048),
            bytes("00"),
        )
        val pending = parse(data).handoff(24, true)

        val sky = pending.sky[25]!!
        assertEquals(sky.size, 2048)
        assertTrue(sky.all { it == 0xFF.toByte() })
        assertEquals(pending.block[0], LightData.EMPTY_LAYER)
        assertEquals(pending.block[1], LightData.EMPTY_LAYER)
        assertNull(pending.block[2])
        assertNull(pending.sky[24])
    }

    fun `byte based mask is misread as a long based one`() {
        val light = parse(bytes("01 00 00 00 00 02 00 00 00"))

        assertTrue(light.skyMask.isEmpty)
        assertTrue(light.blockMask.isEmpty)
        assertEquals(light.skyArrays.size, 2)
    }

    fun `nibble layout`() {
        val array = ByteArray(2048)
        array[0] = 0x21
        array[8] = 0xF0.toByte()
        array[128] = 0x07
        val data = concat(bytes("01 01 00 00 00 01 80 10"), array, bytes("00"))
        val sky = parse(data).handoff(24, true).sky[0]!!

        assertEquals(layer(sky[0], 0), 1)
        assertEquals(layer(sky[0], 1), 2)
        assertEquals(layer(sky[8], 16), 0)
        assertEquals(layer(sky[8], 17), 15)
        assertEquals(layer(sky[128], 256), 7)
        assertEquals(layer(sky[129], 257), 0)
    }

    fun `data bit without an array errors when the task runs`() {
        val light = parse(bytes("01 01 00 00 00 00 00"))
        assertTrue(runCatching { light.handoff(24, true) }.exceptionOrNull() != null)
    }

    fun `array shorter than 2048 errors when the task runs`() {
        val light = parse(concat(bytes("01 01 00 00 00 01 10"), ByteArray(16), bytes("00")))
        assertTrue(runCatching { light.handoff(24, true) }.exceptionOrNull() != null)
    }

    fun `array above 2048 is a decode error`() {
        val data = concat(bytes("01 01 00 00 00 01 81 10"), ByteArray(2049), bytes("00"))
        assertTrue(runCatching { parse(data) }.exceptionOrNull() != null)
    }

    fun `no sky dimension consumes empty bits`() {
        val light = parse(bytes("00 00 01 01 00 00 00"))
        val pending = light.handoff(24, false)

        assertTrue(pending.sky.all { it == null })
    }

    fun `no sky dimension still needs a sky array for a data bit`() {
        val light = parse(bytes("01 01 00 00 00 00 00"))
        assertTrue(runCatching { light.handoff(24, false) }.exceptionOrNull() != null)
    }

    fun `no sky dimension discards a taken sky array`() {
        val light = parse(concat(bytes("01 01 00 00 00 01 80 10"), ByteArray(2048), bytes("00")))
        val pending = light.handoff(24, false)

        assertTrue(pending.sky.all { it == null })
    }

    fun `light update packets are decoded, not skipped`() {
        val type = DefaultPackets.S2C[ProtocolStates.PLAY]!!["light_update"]!!
        assertFalse(type.extra?.skip(session) ?: false)
    }

    fun `light update queues a pending layer and enables light`() {
        val chunk = session.world.chunks.update(ChunkPosition(1, -1), ChunkData(), false)
        val body = bytes("01 FF FF FF FF 0F 00 00 00 01 01 00 00")

        ChunkLightS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session)
        session.world.lightTasks.frame()

        val pending = session.world.light.block.pending[LightStorage.key(1, session.world.dimension.minSection - 1, -1)]!!
        assertTrue(pending.byteless)
        assertEquals(pending.value, 0)
        assertTrue(chunk.light.enabled)
    }
}
