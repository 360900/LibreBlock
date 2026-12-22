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

package org.libreblock.data.registries.blocks.flags

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.blocks.flags.FaceShape.Rect
import org.libreblock.data.registries.shapes.aabb.AABB
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Face coverage of the culling test: every grid cell of the target inside a rectangle, computed without boxing. */
class FaceShapeCoverageTest {
    private val values = doubleArrayOf(0.0, -0.0, 0.125, 0.25, 0.375, 0.5, 0.625, 0.75, 0.875, 1.0)

    /** The grid sweep over boxed, distinct, sorted edge lists that the culling test used before. */
    private fun reference(rectangles: List<Rect>, other: List<Rect>): Boolean {
        if (other.isEmpty()) return true
        if (rectangles.isEmpty()) return false
        for (target in other) {
            val us = (rectangles.map { it.u1 } + rectangles.map { it.u2 } + target.u1 + target.u2).distinct().sorted()
            val vs = (rectangles.map { it.v1 } + rectangles.map { it.v2 } + target.v1 + target.v2).distinct().sorted()
            for (u in us.zipWithNext()) for (v in vs.zipWithNext()) {
                val uCenter = (u.first + u.second) / 2
                val vCenter = (v.first + v.second) / 2
                if (!target.contains(uCenter, vCenter)) continue
                if (rectangles.none { it.contains(uCenter, vCenter) }) return false
            }
        }
        return true
    }

    private fun Random.rect(): Rect {
        val u = values[nextInt(values.size)]
        val v = values[nextInt(values.size)]
        return Rect(u, v, maxOf(u, values[nextInt(values.size)]), maxOf(v, values[nextInt(values.size)]))
    }

    @Test
    fun `random shapes match the reference sweep`() {
        val random = Random(1234)
        repeat(20000) {
            val a = List(random.nextInt(4)) { random.rect() }
            val b = List(random.nextInt(4)) { random.rect() }
            assertEquals(reference(a, b), FaceShape(a).covers(FaceShape(b)), "$a covers $b")
        }
    }

    @Test
    fun `face sections ignore boxes outside the slice`() {
        val outside = mapOf(
            "down" to AABB(0.0, -0.5, 0.0, 1.0, -0.25, 1.0),
            "up" to AABB(0.0, 1.25, 0.0, 1.0, 1.5, 1.0),
            "north" to AABB(0.0, 0.0, -0.5, 1.0, 1.0, -0.25),
            "south" to AABB(0.0, 0.0, 1.25, 1.0, 1.0, 1.5),
            "west" to AABB(-0.5, 0.0, 0.0, -0.25, 1.0, 1.0),
            "east" to AABB(1.25, 0.0, 0.0, 1.5, 1.0, 1.0),
        )
        for ((direction, box) in outside) assertTrue(FaceShape.of(box, direction).empty, direction)
        assertFalse(FaceShape.of(AABB(0.0, 0.0, -0.25, 1.0, 1.0, 0.25), "north").empty)
    }

    @Test
    fun `slabs and full faces`() {
        val full = FaceShape(listOf(Rect(0.0, 0.0, 1.0, 1.0)))
        val lower = FaceShape(listOf(Rect(0.0, 0.0, 1.0, 0.5)))
        val upper = FaceShape(listOf(Rect(0.0, 0.5, 1.0, 1.0)))
        assertTrue(full.isFull)
        assertFalse(lower.isFull)
        assertTrue(full.covers(lower))
        assertFalse(lower.covers(full))
        assertFalse(lower.covers(upper))
        assertTrue(lower.fullWith(upper))
        assertTrue(FaceShape(listOf(Rect(0.0, 0.0, 0.5, 1.0), Rect(0.5, 0.0, 1.0, 1.0))).isFull)
        assertTrue(lower.covers(FaceShape.EMPTY))
        assertFalse(FaceShape.EMPTY.covers(lower))
        assertTrue(lower.covers(0.25, 0.0, 0.75, 0.5))
        assertFalse(lower.covers(0.25, 0.0, 0.75, 0.75))
    }
}
