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
import kotlin.math.abs

/** Back to front sorting of translucent terrain (rendering/terrain, Translucent sorting) */
object TranslucentSorting {
    const val NEARBY_SECTIONS = 2
    const val MIN_BUDGET = 15

    /**
     * @param centres the centre (midpoint of corners 0 and 2) of each quad, 3 floats per quad
     * @return the quads, farthest from the camera first; equal distances keep their order
     */
    fun order(centres: FloatArray, x: Float, y: Float, z: Float): IntArray {
        val count = centres.size / 3
        val keys = FloatArray(count) {
            val dx = centres[it * 3 + 0] - x
            val dy = centres[it * 3 + 1] - y
            val dz = centres[it * 3 + 2] - z
            dx * dx + dy * dy + dz * dz
        }
        return (0 until count).sortedByDescending { keys[it] }.toIntArray()
    }

    fun pointOfView(camera: SectionPosition, section: SectionPosition) = SectionPosition(
        (camera.x - section.x).coerceIn(-1, 1),
        (camera.y - section.y).coerceIn(-1, 1),
        (camera.z - section.z).coerceIn(-1, 1),
    )

    fun isAxisAligned(pointOfView: SectionPosition) = pointOfView.x == 0 || pointOfView.y == 0 || pointOfView.z == 0

    fun isNearby(camera: SectionPosition, section: SectionPosition) = abs(camera.x - section.x) <= NEARBY_SECTIONS && abs(camera.y - section.y) <= NEARBY_SECTIONS && abs(camera.z - section.z) <= NEARBY_SECTIONS

    fun budget(visible: Int) = maxOf(visible / 8, MIN_BUDGET)

    /** Index buffer of the quads in [order]: triangles (0, 1, 2) and (2, 3, 0) of each quad's own corners, or native quads */
    fun indices(order: IntArray, triangles: Boolean): IntArray {
        val size = if (triangles) 6 else 4
        val indices = IntArray(order.size * size)
        for ((index, quad) in order.withIndex()) {
            val offset = quad * 4
            val start = index * size
            if (triangles) {
                indices[start + 0] = offset + 0; indices[start + 1] = offset + 3; indices[start + 2] = offset + 2
                indices[start + 3] = offset + 2; indices[start + 4] = offset + 1; indices[start + 5] = offset + 0
            } else {
                indices[start + 0] = offset + 0; indices[start + 1] = offset + 3; indices[start + 2] = offset + 2; indices[start + 3] = offset + 1
            }
        }
        return indices
    }
}
