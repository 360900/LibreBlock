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

package org.libreblock.gui.rendering.sky.weather

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class LightningGeometryTest {

    /** Every pass replays [draws] from the start, then repeats [fill]. */
    private fun source(draws: IntArray, fill: Int): () -> (Int) -> Int = {
        var index = 0
        { _: Int -> if (index < draws.size) draws[index++] else fill }
    }

    private fun assertVec(expected: Vec3f, actual: Vec3f) {
        assertEquals(expected.x, actual.x, 1.0e-5f)
        assertEquals(expected.y, actual.y, 1.0e-5f)
        assertEquals(expected.z, actual.z, 1.0e-5f)
    }

    @Test
    fun `seeded bolt trunk`() {
        val segments = LightningGeometry.segments(source(intArrayOf(7, 2, 4, 9), 5))
        assertEquals(4 * 14, segments.size)
        val seven = segments[0]
        assertEquals(LightningGeometry.Segment(7, -1.0f, -1.0f, seven.topRadius, 1.0f, -4.0f, seven.bottomRadius), seven)
        assertEquals(0.17f, seven.topRadius, 1.0e-6f)
        assertEquals(0.16f, seven.bottomRadius, 1.0e-6f)
        val quad = LightningGeometry.quads(seven)
        assertVec(Vec3f(0.84f, 112.0f, -4.16f), quad[0])
        assertVec(Vec3f(-1.17f, 128.0f, -1.17f), quad[1])
        assertVec(Vec3f(-0.83f, 128.0f, -1.17f), quad[2])
        assertVec(Vec3f(1.16f, 112.0f, -4.16f), quad[3])
        val six = segments[1]
        assertEquals(listOf(1.0f, -4.0f, 0.0f, 0.0f), listOf(six.topX, six.topZ, six.bottomX, six.bottomZ))
        assertEquals(0.15f, six.bottomRadius, 1.0e-6f)
        for (segment in segments.subList(2, 8)) assertEquals(listOf(0.0f, 0.0f, 0.0f, 0.0f), listOf(segment.topX, segment.topZ, segment.bottomX, segment.bottomZ))
    }

    @Test
    fun `every layer repeats the centre line`() {
        val segments = LightningGeometry.segments(source(intArrayOf(7, 2, 4, 9, 0, 10, 3, 8), 5))
        for (layer in 1 until LightningGeometry.LAYERS) for (index in 0 until 14) {
            val a = segments[index]
            val b = segments[layer * 14 + index]
            assertEquals(listOf(a.topX, a.topZ, a.bottomX, a.bottomZ), listOf(b.topX, b.topZ, b.bottomX, b.bottomZ))
        }
        assertEquals(0.3f * 1.7f, segments[14].topRadius, 1.0e-6f)
    }

    @Test
    fun `trunk segment from stored offsets`() {
        // pairs (0, 0), (5, 5), (5, 5), (5, 5), (0, 1): segment 7 stores (0, 0), the final offset is (15, 16) and the next trunk pair is (0, 0)
        val segments = LightningGeometry.segments(source(intArrayOf(5, 5, 10, 10, 10, 10, 10, 10, 5, 6), 5))
        val seven = segments[0]
        assertEquals(listOf(7, -15.0f, -16.0f, -15.0f, -16.0f), listOf(seven.k, seven.topX, seven.topZ, seven.bottomX, seven.bottomZ))
        assertEquals(0.17f, seven.topRadius, 1.0e-6f)
        assertEquals(0.16f, seven.bottomRadius, 1.0e-6f)
        val quads = LightningGeometry.quads(seven)
        assertEquals(16, quads.size)
        assertEquals(setOf(112.0f, 128.0f), quads.map { it.y }.toSet())
    }

    @Test
    fun `branch segment`() {
        // pairs (3, 4), (5, 5), (5, 5), (2, 2), then zero: segment 6 stores (3, 4) and the final offset is (15, 16); branch 1 draws (2, -3) after the trunk's 16 draws
        val draws = intArrayOf(8, 9, 10, 10, 10, 10, 7, 7, 5, 5, 5, 5, 5, 5, 5, 5, 17, 12)
        val segments = LightningGeometry.segments(source(draws, 5))
        val branch = segments[8]
        assertEquals(6, branch.k)
        assertEquals(listOf(-12.0f, -12.0f, -10.0f, -15.0f), listOf(branch.topX, branch.topZ, branch.bottomX, branch.bottomZ))
        assertEquals(0.1f, branch.topRadius)
        assertEquals(0.1f, branch.bottomRadius)
    }

    @Test
    fun `fog fades the bolt`() {
        val color = LightningGeometry.fade(0.5f)
        assertEquals(listOf(0.225f, 0.225f, 0.25f, 0.15f), color.toList())
    }
}
