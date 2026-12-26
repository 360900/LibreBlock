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

import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.mesh.TerrainMemory
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import kotlin.math.abs

/** Back to front sorting of translucent terrain (rendering/terrain, Translucent sorting) */
object TranslucentSorting {
    const val NEARBY_SECTIONS = 2
    const val MIN_BUDGET = 15

    /**
     * @param centres the centre (midpoint of corners 0 and 2 plus the block position) of each quad, 3 floats per quad
     * @return the quads, farthest from the camera first; equal distances keep their order
     */
    fun order(centres: FloatArray, x: Float, y: Float, z: Float): IntArray {
        val order = IntArray(centres.size / 3)
        order(centres, x, y, z, LongArray(order.size), order)
        return order
    }

    /** Like the other [order], but writes the quads to [order]; [keys] is scratch space of the same size, so nothing is allocated. */
    fun order(centres: FloatArray, x: Float, y: Float, z: Float, keys: LongArray, order: IntArray) {
        for (index in order.indices) {
            val dx = centres[index * 3 + 0] - x
            val dy = centres[index * 3 + 1] - y
            val dz = centres[index * 3 + 2] - z
            // The bits of floats that are not negative sort like their values; the index in the low half keeps ties in order.
            val distance = (dx * dx + dy * dy + dz * dz).toBits()
            keys[index] = ((Int.MAX_VALUE - distance).toLong() shl Int.SIZE_BITS) or index.toLong()
        }
        keys.sort(0, order.size)
        for (index in order.indices) order[index] = keys[index].toInt()
    }

    fun pointOfView(camera: SectionPosition, section: SectionPosition) = SectionPosition(
        (camera.x - section.x).coerceIn(-1, 1),
        (camera.y - section.y).coerceIn(-1, 1),
        (camera.z - section.z).coerceIn(-1, 1),
    )

    fun isAxisAligned(pointOfView: SectionPosition) = pointOfView.x == 0 || pointOfView.y == 0 || pointOfView.z == 0

    fun isNearby(camera: SectionPosition, section: SectionPosition) = abs(camera.x - section.x) <= NEARBY_SECTIONS && abs(camera.y - section.y) <= NEARBY_SECTIONS && abs(camera.z - section.z) <= NEARBY_SECTIONS

    fun budget(visible: Int) = maxOf(visible / 8, MIN_BUDGET)

    /** The face [records] back to front for a camera at [x], [y], [z]; [centres] as in [order] */
    fun sort(centres: FloatArray, records: IntArray, x: Float, y: Float, z: Float) =
        TerrainMemory.heap.large(centres.size.toLong() + records.size) { records(order(centres, x, y, z), records) } // the order takes as much as the centres

    /** The face records (see [org.libreblock.gui.rendering.chunk.mesh.TerrainPacking]) of [records] in [order] */
    fun records(order: IntArray, records: IntArray): IntArray {
        val sorted = IntArray(order.size * TerrainPacking.FACE_INTS)
        for ((index, face) in order.withIndex()) records.copyInto(sorted, index * TerrainPacking.FACE_INTS, face * TerrainPacking.FACE_INTS, (face + 1) * TerrainPacking.FACE_INTS)
        return sorted
    }
}
