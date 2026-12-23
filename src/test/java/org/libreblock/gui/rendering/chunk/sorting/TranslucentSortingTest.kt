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

package org.libreblock.gui.rendering.chunk.sorting

import org.junit.jupiter.api.Test
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TranslucentSortingTest {

    @Test
    fun `farthest quad first`() {
        val centres = floatArrayOf(3.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f)
        assertEquals(listOf(1, 0), TranslucentSorting.order(centres, 0.0f, 0.0f, 0.0f).toList())
    }

    @Test
    fun `equal distances keep their order`() {
        val centres = floatArrayOf(1.0f, 0.0f, 0.0f, -1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f)
        assertEquals(listOf(0, 1, 2), TranslucentSorting.order(centres, 0.0f, 0.0f, 0.0f).toList())
    }

    @Test
    fun `many quads match a stable descending sort`() {
        val random = Random(42)
        // whole coordinates make many equal distances
        val centres = FloatArray(500 * 3) { random.nextInt(-4, 5).toFloat() }
        val distances = List(500) { centres[it * 3] * centres[it * 3] + centres[it * 3 + 1] * centres[it * 3 + 1] + centres[it * 3 + 2] * centres[it * 3 + 2] }
        assertEquals(distances.indices.sortedByDescending { distances[it] }, TranslucentSorting.order(centres, 0.0f, 0.0f, 0.0f).toList())
    }

    @Test
    fun `points of view`() {
        val camera = SectionPosition(2, 4, 7)
        val first = TranslucentSorting.pointOfView(camera, SectionPosition(2, 4, 9))
        assertEquals(SectionPosition(0, 0, -1), first)
        assertTrue(TranslucentSorting.isAxisAligned(first))

        val second = TranslucentSorting.pointOfView(camera, SectionPosition(1, 4, 9))
        assertEquals(SectionPosition(1, 0, -1), second)
        assertTrue(TranslucentSorting.isAxisAligned(second))

        val third = TranslucentSorting.pointOfView(camera, SectionPosition(1, 3, 9))
        assertEquals(SectionPosition(1, 1, -1), third)
        assertFalse(TranslucentSorting.isAxisAligned(third))
    }

    @Test
    fun `nearby sections and budget`() {
        val camera = SectionPosition(0, 0, 0)
        assertTrue(TranslucentSorting.isNearby(camera, SectionPosition(2, -2, 2)))
        assertFalse(TranslucentSorting.isNearby(camera, SectionPosition(3, 0, 0)))
        assertEquals(15, TranslucentSorting.budget(40))
        assertEquals(25, TranslucentSorting.budget(200))
    }

    @Test
    fun `face records are reordered, not their quads`() {
        val records = IntArray(3 * TerrainPacking.FACE_INTS) { it / TerrainPacking.FACE_INTS * 100 + it % TerrainPacking.FACE_INTS }
        val sorted = TranslucentSorting.records(intArrayOf(2, 0, 1), records)
        assertEquals(records.copyOfRange(16, 24).toList(), sorted.copyOfRange(0, 8).toList())
        assertEquals(records.copyOfRange(0, 8).toList(), sorted.copyOfRange(8, 16).toList())
        assertEquals(records.copyOfRange(8, 16).toList(), sorted.copyOfRange(16, 24).toList())
    }
}
