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

package org.libreblock.gui.rendering.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class DepthOrderTest {
    private val tolerance = 1.0f / 128.0f

    /** Small faces of the three directions an item shows in the gui, all over the cell */
    private fun faces(count: Int, size: Float): List<DepthOrder.Piece<Int>> {
        val random = Random(1)
        val directions = listOf(floatArrayOf(0.7f, 0.35f, 0.6f, 0.0f, 0.87f, -0.5f), floatArrayOf(-0.7f, 0.35f, 0.6f, 0.0f, 0.87f, -0.5f), floatArrayOf(0.7f, 0.35f, 0.6f, -0.7f, 0.35f, 0.6f))
        return List(count) { index ->
            val (ax, ay, az, bx, by) = directions[index % 3]
            val bz = directions[index % 3][5]
            val origin = FloatArray(3) { random.nextFloat() }
            val a = size * (1.0f + random.nextFloat())
            val b = size * (1.0f + random.nextFloat())
            fun point(s: Float, t: Float) = floatArrayOf(origin[0] + s * ax + t * bx, origin[1] + s * ay + t * by, origin[2] + s * az + t * bz)
            DepthOrder.Piece(listOf(point(0.0f, 0.0f), point(a, 0.0f), point(a, b), point(0.0f, b)), index, true)
        }
    }

    /** The depth of [piece] at ([x], [y]), null outside of it */
    private fun depth(piece: DepthOrder.Piece<Int>, x: Float, y: Float): Float? {
        for ((i, j, k) in listOf(Triple(0, 1, 2), Triple(0, 2, 3))) {
            val (a, b, c) = Triple(piece.points[i], piece.points[j], piece.points[k])
            val area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1])
            if (area == 0.0f) continue
            val v = ((x - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (y - a[1])) / area
            val w = ((b[0] - a[0]) * (y - a[1]) - (x - a[0]) * (b[1] - a[1])) / area
            if (v >= 0.0f && w >= 0.0f && v + w <= 1.0f) return a[2] + v * (b[2] - a[2]) + w * (c[2] - a[2])
        }
        return null
    }

    @Test
    fun `thousands of small faces are hardly split`() {
        val faces = faces(6000, 0.005f)
        val coarse = DepthOrder.sort(faces, tolerance, true)
        assertTrue(coarse.size < faces.size * 1.1f, "${coarse.size}")
        val exact = DepthOrder.sort(faces, 1.0e-3f).size
        assertTrue(exact > coarse.size * 1.5f, "$exact ${coarse.size}")
        assertEquals(faces.size, coarse.mapTo(HashSet()) { it.source }.size)
    }

    @Test
    fun `coarse sorting draws the nearest face last, up to its tolerance`() {
        val order = DepthOrder.sort(faces(3000, 0.025f), tolerance, true)
        val random = Random(2)
        var seen = 0
        repeat(500) {
            val x = random.nextFloat()
            val y = random.nextFloat()
            val depths = order.mapNotNull { depth(it, x, y) }
            if (depths.size < 2) return@repeat
            seen++
            assertTrue(depths.last() >= depths.max() - 4 * tolerance, "$x $y: ${depths.last()} ${depths.max()}")
        }
        assertTrue(seen > 200, "$seen")
    }
}
