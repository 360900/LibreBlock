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

import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape

/** A 2D cross-section of an occlusion shape, see spec `block/state-flags` "Face shape". */
class FaceShape(private val rectangles: List<Rect>) {
    val empty get() = rectangles.isEmpty()

    private val full by lazy { covers(UNIT) }
    val isFull get() = full

    fun covers(other: FaceShape): Boolean {
        if (other.empty) return true
        if (empty) return false
        for (rect in other.rectangles) {
            if (!covers(rect)) return false
        }
        return true
    }

    fun covers(u1: Double, v1: Double, u2: Double, v2: Double) = !empty && covers(Rect(u1, v1, u2, v2))

    /** Whether this face and [other] together cover the whole face. */
    fun fullWith(other: FaceShape): Boolean {
        if (isFull || other.isFull) return true
        if (empty || other.empty) return false
        return FaceShape(rectangles + other.rectangles).isFull
    }

    /** Every cell of the grid spanned by all rectangle edges and [target] that lies in [target] is covered by a rectangle. */
    private fun covers(target: Rect): Boolean {
        val us = DoubleArray(rectangles.size * 2 + 2)
        val vs = DoubleArray(us.size)
        for (index in rectangles.indices) {
            val rect = rectangles[index]
            us[index * 2] = rect.u1; us[index * 2 + 1] = rect.u2
            vs[index * 2] = rect.v1; vs[index * 2 + 1] = rect.v2
        }
        us[us.size - 2] = target.u1; us[us.size - 1] = target.u2
        vs[vs.size - 2] = target.v1; vs[vs.size - 1] = target.v2
        val uCount = distinctSorted(us)
        val vCount = distinctSorted(vs)
        for (u in 0 until uCount - 1) {
            val uCenter = (us[u] + us[u + 1]) / 2
            for (v in 0 until vCount - 1) {
                val vCenter = (vs[v] + vs[v + 1]) / 2
                if (!target.contains(uCenter, vCenter)) continue
                if (!anyContains(uCenter, vCenter)) return false
            }
        }
        return true
    }

    private fun anyContains(u: Double, v: Double): Boolean {
        for (index in rectangles.indices) if (rectangles[index].contains(u, v)) return true
        return false
    }

    data class Rect(val u1: Double, val v1: Double, val u2: Double, val v2: Double) {
        fun contains(u: Double, v: Double) = u >= u1 && u <= u2 && v >= v1 && v <= v2
        override fun toString() = "($u1,$v1)-($u2,$v2)"
    }

    override fun toString() = rectangles.toString()

    companion object {
        /** Sorts [values] and moves the distinct ones to the front, in the order and equality of boxed doubles; returns their count. */
        private fun distinctSorted(values: DoubleArray): Int {
            values.sort()
            var count = 0
            for (value in values) if (count == 0 || java.lang.Double.compare(value, values[count - 1]) != 0) values[count++] = value
            return count
        }

        private val UNIT = FaceShape(listOf(Rect(0.0, 0.0, 1.0, 1.0)))
        private const val EPSILON = 1.0E-7

        val EMPTY = FaceShape(emptyList())

        fun of(shape: Shape?, direction: String): FaceShape {
            val boxes = when (shape) {
                null -> emptyList()
                is AABB -> listOf(shape)
                is AABBList -> shape.aabbs.toList()
                else -> emptyList()
            }
            val rectangles = boxes.mapNotNull { box(it, direction) }
            return if (rectangles.isEmpty()) EMPTY else FaceShape(rectangles)
        }

        private fun box(box: AABB, direction: String): Rect? = when (direction) {
            "down" -> if (box.min.y > EPSILON || box.max.y < EPSILON) null else Rect(box.min.x, box.min.z, box.max.x, box.max.z)
            "up" -> if (box.max.y < 1.0 - EPSILON || box.min.y > 1.0 - EPSILON) null else Rect(box.min.x, box.min.z, box.max.x, box.max.z)
            "north" -> if (box.min.z > EPSILON || box.max.z < EPSILON) null else Rect(box.min.x, box.min.y, box.max.x, box.max.y)
            "south" -> if (box.max.z < 1.0 - EPSILON || box.min.z > 1.0 - EPSILON) null else Rect(box.min.x, box.min.y, box.max.x, box.max.y)
            "west" -> if (box.min.x > EPSILON || box.max.x < EPSILON) null else Rect(box.min.z, box.min.y, box.max.z, box.max.y)
            else -> if (box.max.x < 1.0 - EPSILON || box.min.x > 1.0 - EPSILON) null else Rect(box.min.z, box.min.y, box.max.z, box.max.y)
        }
    }
}
