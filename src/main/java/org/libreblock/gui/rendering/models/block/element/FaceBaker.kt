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

package org.libreblock.gui.rendering.models.block.element

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.state.apply.BlockRotation
import kotlin.math.sqrt

object FaceBaker {
    private val CORNERS = arrayOf(
        intArrayOf(0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1),
        intArrayOf(0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0),
        intArrayOf(1, 1, 0, 1, 0, 0, 0, 0, 0, 0, 1, 0),
        intArrayOf(0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1),
        intArrayOf(0, 1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1),
        intArrayOf(1, 1, 1, 1, 0, 1, 1, 0, 0, 1, 1, 0),
    )

    class Quad(
        val positions: FloatArray,
        val uv: FloatArray,
        val direction: Directions,
        val cull: Directions?,
    )

    fun shouldBake(element: ModelElement, direction: Directions): Boolean {
        var flat: Axes? = null
        for (axis in Axes.VALUES) {
            if (element.from.component(axis) != element.to.component(axis)) continue
            if (flat != null) return false
            flat = axis
        }
        return flat == null || flat == direction.axis
    }

    private fun Vec3f.component(axis: Axes) = when (axis) {
        Axes.X -> x
        Axes.Y -> y
        Axes.Z -> z
    }

    fun corners(direction: Directions, min: FloatArray, max: FloatArray): FloatArray {
        val corners = CORNERS[direction.ordinal]
        return FloatArray(12) { if (corners[it] == 1) max[it % 3] else min[it % 3] }
    }

    fun uv(face: ModelFace, direction: Directions, element: ModelElement): FloatArray {
        val rect = face.uv ?: ModelFace.fallbackUV(direction, element.from, element.to)
        val uv = FloatArray(8)
        for (corner in 0 until 4) {
            val k = (corner + face.rotation) % 4
            uv[corner * 2 + 0] = if (k <= 1) rect.start.x else rect.end.x
            uv[corner * 2 + 1] = if (k == 0 || k == 3) rect.start.y else rect.end.y
        }
        return uv
    }

    /** Rounding decides between two directions at 45 degrees, so every step stays in single precision and in this order. */
    fun direction(positions: FloatArray): Directions {
        val ax = positions[3] - positions[0]
        val ay = positions[4] - positions[1]
        val az = positions[5] - positions[2]
        val bx = positions[6] - positions[0]
        val by = positions[7] - positions[1]
        val bz = positions[8] - positions[2]
        val x = ay * bz - az * by
        val y = az * bx - ax * bz
        val z = ax * by - ay * bx
        val scale = 1.0f / sqrt(x * x + y * y + z * z)
        val nx = x * scale
        val ny = y * scale
        val nz = z * scale
        if (!nx.isFinite() || !ny.isFinite() || !nz.isFinite()) return Directions.UP

        var best = Directions.UP
        var max = 0.0f
        for (direction in Directions.VALUES) {
            val dot = nx * direction.vector.x + ny * direction.vector.y + nz * direction.vector.z
            if (dot <= max) continue
            max = dot
            best = direction
        }
        return best
    }

    private fun reorder(direction: Directions, positions: FloatArray, uv: FloatArray): Boolean {
        val min = FloatArray(3) { axis -> minOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis]) }
        val max = FloatArray(3) { axis -> maxOf(positions[axis], positions[3 + axis], positions[6 + axis], positions[9 + axis]) }
        val canonical = corners(direction, min, max)
        val order = IntArray(4) { target ->
            (0 until 4).firstOrNull { source -> (0 until 3).all { positions[source * 3 + it] == canonical[target * 3 + it] } } ?: return false
        }
        val oldPositions = positions.copyOf()
        val oldUV = uv.copyOf()
        for ((target, source) in order.withIndex()) {
            oldPositions.copyInto(positions, target * 3, source * 3, source * 3 + 3)
            oldUV.copyInto(uv, target * 2, source * 2, source * 2 + 2)
        }
        return true
    }

    fun bake(element: ModelElement, direction: Directions, face: ModelFace, rotation: BlockRotation, uvLock: Boolean): Quad {
        val positions = corners(direction, floatArrayOf(element.from.x, element.from.y, element.from.z), floatArrayOf(element.to.x, element.to.y, element.to.z))
        val uv = uv(face, direction, element)

        element.rotation?.apply(positions)
        if (!rotation.identity) {
            rotation.apply(positions)
            if (uvLock) rotation.lockUV(direction, uv)
        }
        val rotated = direction(positions)
        if (element.rotation == null) reorder(rotated, positions, uv)

        return Quad(positions, uv, rotated, face.cull?.let { rotation.rotate(it) })
    }
}
