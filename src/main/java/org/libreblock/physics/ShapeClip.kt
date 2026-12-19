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

package org.libreblock.physics

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.util.math.DirectionMath

/** Segment clipping against collider shapes. */
object ShapeClip {
    class Hit(val point: Vec3d, val face: Directions, val inside: Boolean)

    /** The entry point of the segment from [start] to [end] into [shape]. With [inside], a segment starting in the shape returns a probe inside it. */
    fun clip(shape: Shape, start: Vec3d, end: Vec3d, inside: Boolean = true): Hit? {
        val boxes: Iterable<AABB> = when (shape) {
            is AABB -> listOf(shape)
            is AABBList -> shape
            else -> return null
        }
        val dx = end.x - start.x
        val dy = end.y - start.y
        val dz = end.z - start.z
        if (inside) {
            if (dx * dx + dy * dy + dz * dz < 1.0E-7) return null
            val probe = Vec3d(start.x + 0.001 * dx, start.y + 0.001 * dy, start.z + 0.001 * dz)
            if (boxes.any { contains(it, probe) }) return Hit(probe, DirectionMath.approximate(dx, dy, dz).inverted, true)
        }
        val best = doubleArrayOf(1.0)
        var face: Directions? = null
        for (box in boxes) {
            face = clip(box, start, dx, dy, dz, best) ?: face
        }
        face ?: return null
        return Hit(Vec3d(start.x + best[0] * dx, start.y + best[0] * dy, start.z + best[0] * dz), face, false)
    }

    private fun clip(box: AABB, s: Vec3d, dx: Double, dy: Double, dz: Double, best: DoubleArray): Directions? {
        var face: Directions? = null
        if (dx > 1.0E-7) {
            face = plane(best, dx, dy, dz, box.min.x, box.min.y, box.max.y, box.min.z, box.max.z, Directions.WEST, s.x, s.y, s.z) ?: face
        } else if (dx < -1.0E-7) {
            face = plane(best, dx, dy, dz, box.max.x, box.min.y, box.max.y, box.min.z, box.max.z, Directions.EAST, s.x, s.y, s.z) ?: face
        }
        if (dy > 1.0E-7) {
            face = plane(best, dy, dz, dx, box.min.y, box.min.z, box.max.z, box.min.x, box.max.x, Directions.DOWN, s.y, s.z, s.x) ?: face
        } else if (dy < -1.0E-7) {
            face = plane(best, dy, dz, dx, box.max.y, box.min.z, box.max.z, box.min.x, box.max.x, Directions.UP, s.y, s.z, s.x) ?: face
        }
        if (dz > 1.0E-7) {
            face = plane(best, dz, dx, dy, box.min.z, box.min.x, box.max.x, box.min.y, box.max.y, Directions.NORTH, s.z, s.x, s.y) ?: face
        } else if (dz < -1.0E-7) {
            face = plane(best, dz, dx, dy, box.max.z, box.min.x, box.max.x, box.min.y, box.max.y, Directions.SOUTH, s.z, s.x, s.y) ?: face
        }
        return face
    }

    private fun plane(best: DoubleArray, d: Double, d1: Double, d2: Double, plane: Double, min1: Double, max1: Double, min2: Double, max2: Double, face: Directions, s: Double, s1: Double, s2: Double): Directions? {
        val k = (plane - s) / d
        val a = s1 + k * d1
        val b = s2 + k * d2
        if (k > 0.0 && k < best[0] && min1 - 1.0E-7 < a && a < max1 + 1.0E-7 && min2 - 1.0E-7 < b && b < max2 + 1.0E-7) {
            best[0] = k
            return face
        }
        return null
    }

    private fun contains(box: AABB, point: Vec3d): Boolean {
        return point.x >= box.min.x && point.x < box.max.x && point.y >= box.min.y && point.y < box.max.y && point.z >= box.min.z && point.z < box.max.z
    }
}
