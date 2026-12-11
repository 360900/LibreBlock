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

package org.libreblock.gui.rendering.models.item

import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.item.GeneratedItemModel.Run
import kotlin.test.assertEquals

/** rendering/items rule 28 and test vector 24. */
class GeneratedItemModelTest {
    private val corner = GeneratedItemModel.runs(16, 16) { x, y -> x == 0 && y == 0 }

    private fun GeneratedItemModel.Face.range(axis: Int) = (0 until 4).map { positions[it * 3 + axis] }.let { Pair(it.min(), it.max()) }
    private fun GeneratedItemModel.Face.uvRange(axis: Int) = (0 until 4).map { uvs[it * 2 + axis] * 16.0f }.let { Pair(it.min(), it.max()) }

    private fun assertRange(expected: Pair<Float, Float>, actual: Pair<Float, Float>) {
        assertEquals(expected.first, actual.first, 0.0001f)
        assertEquals(expected.second, actual.second, 0.0001f)
    }

    private fun List<GeneratedItemModel.Face>.face(direction: Directions) = single { it.direction == direction }

    @Test
    fun `single opaque corner pixel gives one run per side`() {
        assertEquals(setOf(Run(Directions.UP, 0, 0, 0, 0), Run(Directions.DOWN, 0, 0, 0, 0), Run(Directions.EAST, 0, 0, 0, 0), Run(Directions.WEST, 0, 0, 0, 0)), corner)
    }

    @Test
    fun `layer 0 faces`() {
        val faces = GeneratedItemModel.faces(0, 16, 16, corner)
        assertEquals(6, faces.size)
        val south = faces.face(Directions.SOUTH)
        assertRange(Pair(8.49f, 8.49f), south.range(2))
        assertRange(Pair(0.0f, 16.0f), south.range(0))
        assertRange(Pair(0.0f, 16.0f), south.range(1))
        assertRange(Pair(7.51f, 7.51f), faces.face(Directions.NORTH).range(2))

        val up = faces.face(Directions.UP)
        assertRange(Pair(16.0f, 16.0f), up.range(1))
        assertRange(Pair(0.0f, 1.0f), up.range(0))
        assertRange(Pair(7.5f, 8.5f), up.range(2))
        assertRange(Pair(0.01f, 0.99f), up.uvRange(0))
        assertRange(Pair(0.01f, 0.99f), up.uvRange(1))
        assertRange(Pair(15.0f, 15.0f), faces.face(Directions.DOWN).range(1))

        val left = faces.face(Directions.EAST)
        assertRange(Pair(0.0f, 0.0f), left.range(0))
        assertRange(Pair(15.0f, 16.0f), left.range(1))
        assertRange(Pair(1.0f, 1.0f), faces.face(Directions.WEST).range(0))
    }

    @Test
    fun `layer 2 offsets`() {
        val faces = GeneratedItemModel.faces(2, 16, 16, corner)
        assertRange(Pair(7.498f, 8.502f), faces.face(Directions.UP).range(2))
        assertRange(Pair(16.002f, 16.002f), faces.face(Directions.UP).range(1))
        assertRange(Pair(-0.002f, -0.002f), faces.face(Directions.EAST).range(0))
        assertRange(Pair(8.49f, 8.49f), faces.face(Directions.SOUTH).range(2))
    }

    @Test
    fun `front texel matches its position`() {
        val south = GeneratedItemModel.faces(0, 16, 16, corner).face(Directions.SOUTH)
        for (vertex in 0 until 4) {
            assertEquals(south.positions[vertex * 3] / 16.0f, south.uvs[vertex * 2], 0.0001f)
            assertEquals((16.0f - south.positions[vertex * 3 + 1]) / 16.0f, south.uvs[vertex * 2 + 1], 0.0001f)
        }
    }

    @Test
    fun `left edge uv runs down the column`() {
        val runs = GeneratedItemModel.runs(2, 4) { x, _ -> x == 0 }
        assertEquals(Run(Directions.EAST, 0, 0, 0, 3), runs.single { it.direction == Directions.EAST })
        val left = GeneratedItemModel.faces(0, 2, 4, runs).face(Directions.EAST)
        for (vertex in 0 until 4) {
            val top = left.positions[vertex * 3 + 1] == 16.0f
            assertEquals(if (top) 0.01f / 4 else 3.99f / 4, left.uvs[vertex * 2 + 1], 0.0001f)
        }
    }
}
