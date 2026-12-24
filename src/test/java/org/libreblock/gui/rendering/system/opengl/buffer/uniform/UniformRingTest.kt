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

package org.libreblock.gui.rendering.system.opengl.buffer.uniform

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UniformRingTest {

    @Test
    fun `every draw writes a range no earlier draw of the storage wrote`() {
        val ring = UniformRing(1 shl 16, 4096, 256)
        val written = ArrayList<IntRange>()
        for (draw in 0 until 1000) {
            val used = 64 * (1 + draw % 64)
            if (ring.advance(used)) written.clear()
            val range = ring.offset until ring.offset + used
            assertTrue(written.none { it.first <= range.last && range.first <= it.last })
            written += range
        }
    }

    @Test
    fun `ranges are aligned and leave room for a whole block`() {
        for (alignment in intArrayOf(16, 64, 256)) {
            val ring = UniformRing(10000, 4096, alignment)
            for (draw in 0 until 100) {
                ring.advance(64 + draw)
                assertEquals(0, ring.offset % alignment)
                assertTrue(ring.offset + 4096 <= 10000)
            }
        }
    }

    @Test
    fun `new storage only once the buffer is used up`() {
        val ring = UniformRing(1024, 512, 256)
        assertFalse(ring.advance(512)); assertEquals(0, ring.offset)
        assertFalse(ring.advance(512)); assertEquals(512, ring.offset)
        assertTrue(ring.advance(512)); assertEquals(0, ring.offset)
        assertFalse(ring.advance(1)); assertEquals(512, ring.offset)
    }
}
