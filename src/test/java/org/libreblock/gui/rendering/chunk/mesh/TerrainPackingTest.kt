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

package org.libreblock.gui.rendering.chunk.mesh

import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** rendering/shaders-core, Packed texel buffer layouts and its test vectors */
class TerrainPackingTest {

    @Test
    fun `position channels pack and unpack`() {
        assertEquals(7, TerrainPacking.pack(0.0f))
        assertEquals(0.0f, TerrainPacking.unpack(7))
        assertEquals(232, TerrainPacking.pack(15.0f))
        assertEquals(15.0f, TerrainPacking.unpack(232))
        assertEquals(0, TerrainPacking.pack(-7.0f / 15.0f))
        assertEquals(-7.0f / 15.0f, TerrainPacking.unpack(0))
    }

    @Test
    fun `random offsets snap to 1 15 block`() {
        assertEquals(5 * 15 + 3 + 7, TerrainPacking.pack(5.2f))
        assertEquals(5.0f + 3.0f / 15.0f, TerrainPacking.unpack(TerrainPacking.pack(5.2f)), 0.000001f)
    }

    @Test
    fun `light keeps the block byte low and the sky byte high`() {
        assertEquals(0xF000, TerrainPacking.light(0x00F00000))
        assertEquals(0x00F0, TerrainPacking.light(0x000000F0))
        assertEquals(0x8030, TerrainPacking.light(0x00800030))
    }

    @Test
    fun `tint red green and blue in bytes 5 6 and 7`() {
        assertEquals(0x33221100, TerrainPacking.color(0x112233))
        assertEquals(0x33221100, TerrainPacking.color(0xFF112233.toInt()))
    }

    @Test
    fun `face record`() {
        val data = IntArray(TerrainPacking.FACE_INTS + 2) { -1 }
        TerrainPacking.face(data, 1, 7, 8, 232, 0x112233, intArrayOf(255, 204, 153, 127), intArrayOf(0x00F000F0, 0, 0x00100020, 0x00F00000), 42)
        assertContentEquals(intArrayOf(-1, (232 shl 16) or (8 shl 8) or 7, 0x33221100, 255 or (204 shl 8) or (153 shl 16) or (127 shl 24), 0xF0F0, 0x1020 or (0xF000 shl 16), 42, 0, 0, -1), data)
    }

    @Test
    fun `baked quad corner`() {
        val data = IntArray(TerrainPacking.QUAD_INTS)
        TerrainPacking.corner(data, 0, 2, 1.0f, 0.5f, 0.0f, 0.25f, 0.75f, 0x08001003)
        assertContentEquals(intArrayOf(1.0f.toRawBits(), 0.5f.toRawBits(), 0.0f.toRawBits(), 0.25f.toRawBits(), 0.75f.toRawBits(), 0x08001003, 0, 0), data.copyOfRange(16, 24))
        assertContentEquals(IntArray(16), data.copyOfRange(0, 16))
    }
}
