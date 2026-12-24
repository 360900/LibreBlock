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

package org.libreblock.gui.rendering.system.base.texture.array

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArrayGrowthTest {

    @Test
    fun `layer bytes count every mipmap level`() {
        assertEquals(16L * 16 * 4, ArrayGrowth.bytes(16, 0))
        assertEquals((256L + 64 + 16 + 4 + 1) * 4, ArrayGrowth.bytes(16, 4))
    }

    @Test
    fun `a grown array has spare layers`() {
        assertEquals(9, ArrayGrowth.capacity(1, 1024, 2048))
        assertEquals(900, ArrayGrowth.capacity(800, 1024, 2048))
    }

    @Test
    fun `the spare layers respect the layer limit and the memory`() {
        assertEquals(2048, ArrayGrowth.capacity(2040, 1024, 2048))
        assertEquals(2048, ArrayGrowth.capacity(2048, 1024, 2048))
        val large = ArrayGrowth.bytes(1024, 0)
        assertEquals(104, ArrayGrowth.capacity(100, large, 2048))
    }

    @Test
    fun `large layers have one spare layer, with mipmaps too`() {
        for (resolution in intArrayOf(2048, 4096)) for (levels in 0..4) {
            val bytes = ArrayGrowth.bytes(resolution, levels)
            assertEquals(4, ArrayGrowth.capacity(3, bytes, 31))
            assertEquals(31, ArrayGrowth.capacity(31, bytes, 31))
            assertTrue(ArrayGrowth.low(0, 4, bytes, 31))
        }
    }

    @Test
    fun `textures loaded early are bounded by the bytes of their square layers`() {
        val small = (0 until 500).associate { "small$it" to Vec2i(16, 16) }
        val thin = (0 until 100).associate { "thin$it" to Vec2i(1024, 4) }
        assertEquals(small.keys, ArrayGrowth.early(small, 4, 4096))
        val early = ArrayGrowth.early(thin + small, 4, 4096)
        assertTrue(early.containsAll(small.keys))
        assertEquals(5, early.size - small.size)
        assertEquals(setOf("fits"), ArrayGrowth.early(mapOf("large" to Vec2i(4096, 1), "fits" to Vec2i(9, 9)), 0, 2048))
    }

    @Test
    fun `a larger array starts before the spare layers are used up`() {
        assertFalse(ArrayGrowth.low(100, 900, 1024, 2048))
        assertTrue(ArrayGrowth.low(50, 900, 1024, 2048))
        assertFalse(ArrayGrowth.low(0, 2048, 1024, 2048))
    }

    @Test
    fun `a new array is not low right away`() {
        for (resolution in intArrayOf(16, 64, 256, 1024, 2048, 4096)) for (layers in intArrayOf(1, 7, 100, 1000)) {
            val bytes = ArrayGrowth.bytes(resolution, 4)
            val capacity = ArrayGrowth.capacity(layers, bytes, 4096)
            assertFalse(ArrayGrowth.low(capacity - layers, capacity, bytes, 4096), "$layers layers of $resolution")
        }
    }
}
