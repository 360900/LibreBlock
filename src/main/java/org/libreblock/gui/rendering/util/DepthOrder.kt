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

import kotlin.math.abs
import kotlin.math.sqrt

/** Back to front ordering of convex planar polygons for a viewer at +Z: a BSP tree splits every face on the planes before it, so overlapping and crossing faces draw as a depth test shows them. Each point holds (x, y, z, payload...), a larger z being nearer; payload channels interpolate with the positions. */
object DepthOrder {
    class Piece<T>(val points: List<FloatArray>, val source: T, val whole: Boolean = false)

    /**
     * [sideTolerance] is how far a mostly one-sided piece may overhang a plane before it is split along it.
     * [coarse] also leaves a piece whole that overhangs both sides by less: exact splits cut thousands of small faces into a hundred times as many.
     */
    fun <T> sort(entries: List<Piece<T>>, sideTolerance: Float = EPSILON, coarse: Boolean = false): ArrayList<Piece<T>> {
        val output = ArrayList<Piece<T>>(entries.size)
        fun emit(piece: Piece<T>) {
            if (piece.whole) {
                output += piece
                return
            }
            val points = piece.points
            for (index in 1 until points.size - 1) {
                output += Piece(listOf(points[0], points[index], points[index + 1], points[index + 1]), piece.source)
            }
        }
        fun visit(pieces: List<Piece<T>>) {
            if (pieces.isEmpty()) return
            val root = pieces[0]
            val plane = plane(root.points)
            if (plane == null) {
                emit(root)
                return visit(pieces.subList(1, pieces.size))
            }
            val front = ArrayList<Piece<T>>()
            val back = ArrayList<Piece<T>>()
            val on = arrayListOf(root)
            for (index in 1 until pieces.size) split(pieces[index], plane, sideTolerance, coarse, front, back, on)
            val (far, near) = if (plane[2] >= 0.0f) Pair(back, front) else Pair(front, back)
            visit(far)
            for (piece in on) emit(piece)
            visit(near)
        }
        visit(entries)
        return output
    }

    /** The plane (nx, ny, nz, d) of [points] by Newell's method, null for a degenerate piece. */
    private fun plane(points: List<FloatArray>): FloatArray? {
        var x = 0.0f; var y = 0.0f; var z = 0.0f
        for ((index, a) in points.withIndex()) {
            val b = points[(index + 1) % points.size]
            x += (a[1] - b[1]) * (a[2] + b[2])
            y += (a[2] - b[2]) * (a[0] + b[0])
            z += (a[0] - b[0]) * (a[1] + b[1])
        }
        val length = sqrt(x * x + y * y + z * z)
        if (length < 1.0e-6f) return null
        val c = points.fold(FloatArray(3)) { sum, point -> sum[0] += point[0]; sum[1] += point[1]; sum[2] += point[2]; sum }
        val d = -(x * c[0] + y * c[1] + z * c[2]) / points.size / length
        return floatArrayOf(x / length, y / length, z / length, d)
    }

    private fun <T> split(piece: Piece<T>, plane: FloatArray, sideTolerance: Float, coarse: Boolean, front: MutableList<Piece<T>>, back: MutableList<Piece<T>>, on: MutableList<Piece<T>>) {
        val distances = piece.points.map { plane[0] * it[0] + plane[1] * it[1] + plane[2] * it[2] + plane[3] }
        val min = distances.min(); val max = distances.max()
        when {
            maxOf(abs(min), abs(max)) <= EPSILON -> on += piece
            min >= -EPSILON -> front += piece
            max <= EPSILON -> back += piece
            min >= -sideTolerance && max > sideTolerance -> front += piece
            max <= sideTolerance && min < -sideTolerance -> back += piece
            coarse && min >= -sideTolerance -> (if (max >= -min) front else back) += piece
            else -> {
                val inFront = ArrayList<FloatArray>()
                val behind = ArrayList<FloatArray>()
                for ((index, a) in piece.points.withIndex()) {
                    val next = (index + 1) % piece.points.size
                    val b = piece.points[next]
                    val da = distances[index]
                    val db = distances[next]
                    if (da >= -EPSILON) inFront += a
                    if (da <= EPSILON) behind += a
                    if ((da > EPSILON && db < -EPSILON) || (da < -EPSILON && db > EPSILON)) {
                        val t = da / (da - db)
                        val point = FloatArray(a.size) { a[it] + t * (b[it] - a[it]) }
                        inFront += point
                        behind += point
                    }
                }
                if (inFront.size >= 3) front += Piece(inFront, piece.source)
                if (behind.size >= 3) back += Piece(behind, piece.source)
            }
        }
    }

    private const val EPSILON = 1.0e-4f
}
