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

/**
 * Back to front ordering of the planar quads of one moving model for a viewer at +Z, with the picture of [DepthOrder]: a BSP tree whose splitting faces are searched
 * once and remembered, as any choice of them draws the same picture. Faces in the same place are split together. While the model stands still its pieces are kept.
 */
class DepthTree {
    private var faces: List<FloatArray> = emptyList()
    private var pieces: List<Piece> = emptyList()
    private var tree: Node? = null
    private var searched = 0

    /** A convex part of the face with the index [face]: four [points] of [POINT] numbers (x, y, z, the weights of the four corners), or null for the whole face. */
    class Piece(val face: Int, val points: FloatArray?)

    /** Orders [faces], each (x, y, z) of four corners with a larger z being nearer. Faces seen edge-on cover nothing and are left out. */
    fun sort(faces: List<FloatArray>): List<Piece> {
        if (faces.size != this.faces.size) {
            tree = null
        } else if (faces.indices.all { faces[it] contentEquals this.faces[it] }) {
            return pieces
        }
        val search = tree == null
        val sorter = Sorter(ArrayList(pieces.size + SLACK), if (search) FIRST_CANDIDATES else CANDIDATES)
        tree = sorter.visit(parts(faces), tree)
        this.faces = faces
        this.pieces = sorter.output
        if (search) searched = pieces.size
        if (pieces.size > searched + searched / 4 + SLACK) tree = null // the model moved too far from the pose of the search
        return pieces
    }

    /** The parts of [faces], the largest first. */
    private fun parts(faces: List<FloatArray>): ArrayList<Part> {
        val places = HashMap<Place, Face>(faces.size * 2)
        val parts = ArrayList<Part>(faces.size)
        for ((index, positions) in faces.withIndex()) {
            val place = Place(positions)
            val known = places[place]
            if (known != null) {
                known.indices += index
                continue
            }
            val part = part(index, positions) ?: continue
            places[place] = part.face
            parts += part
        }
        parts.sortByDescending { it.face.area }
        return parts
    }

    private class Place(val positions: FloatArray) {
        private val hash = positions.contentHashCode()

        override fun hashCode() = hash
        override fun equals(other: Any?) = other is Place && positions contentEquals other.positions
    }

    /** The faces [indices] in one place, on the plane [x], [y], [z], [d]. */
    private class Face(val index: Int, val area: Float, val x: Float, val y: Float, val z: Float, val d: Float) {
        val indices = arrayListOf(index)

        fun distance(points: FloatArray, offset: Int) = x * points[offset] + y * points[offset + 1] + z * points[offset + 2] + d
    }

    /** The convex part of [face] with the corners [points], [POINT] numbers each. */
    private class Part(val face: Face, val points: FloatArray, val whole: Boolean)

    /** Splits along the face with the index [face]; its sides stay the same however the model turns. */
    private class Node(val face: Int) {
        var front: Node? = null
        var back: Node? = null
    }

    /** The parts in front of, behind and on a plane. */
    private class Sides(size: Int) {
        val front = ArrayList<Part>(size)
        val back = ArrayList<Part>(size)
        var on: ArrayList<Part>? = null
    }

    private class Sorter(val output: ArrayList<Piece>, private val candidates: Int) {
        private val distances = FloatArray(MAX_POINTS)
        private val front = FloatArray(MAX_POINTS * POINT)
        private val back = FloatArray(MAX_POINTS * POINT)

        fun visit(parts: ArrayList<Part>, known: Node?): Node? {
            if (parts.isEmpty()) return known
            if (parts.size == 1) {
                emit(parts[0])
                return known
            }
            val remembered = known?.let { find(parts, it.face) }
            val root = remembered ?: search(parts)
            val node = if (remembered != null) known else Node(root.face.index)
            val sides = sides(parts, root)
            val away = root.face.z < 0.0f
            if (away) node.front = visit(sides.front, node.front) else node.back = visit(sides.back, node.back)
            sides.on?.let { emit(it + root) } ?: emit(root)
            if (away) node.back = visit(sides.back, node.back) else node.front = visit(sides.front, node.front)
            return node
        }

        private fun find(parts: ArrayList<Part>, face: Int): Part? {
            for (index in 0 until parts.size) {
                val part = parts[index]
                if (part.face.index == face) return part
            }
            return null
        }

        /** Cuts all [parts] but [root] along its plane. */
        private fun sides(parts: ArrayList<Part>, root: Part): Sides {
            val sides = Sides(parts.size)
            for (part in parts) {
                if (part === root) continue
                when (side(part, root.face)) {
                    FRONT -> sides.front += part
                    BACK -> sides.back += part
                    SPLIT -> split(part, sides.front, sides.back)
                    else -> (sides.on ?: ArrayList<Part>().also { sides.on = it }) += part
                }
            }
            return sides
        }

        /** The one of the [candidates] largest [parts] whose plane splits the fewest others. */
        private fun search(parts: ArrayList<Part>): Part {
            var best = parts[0]
            var lowest = Int.MAX_VALUE
            for (index in 0 until minOf(parts.size, candidates)) {
                val candidate = parts[index]
                var balance = 0
                var splits = 0
                for (part in parts) {
                    if (part === candidate) continue
                    when (side(part, candidate.face)) {
                        FRONT -> balance++
                        BACK -> balance--
                        SPLIT -> splits++
                    }
                    if (splits * SPLIT_COST >= lowest) break
                }
                val cost = splits * SPLIT_COST + abs(balance)
                if (cost >= lowest) continue
                lowest = cost
                best = candidate
            }
            return best
        }

        /** Where [part] is seen from the plane of [face], leaving the [distances] of its points. */
        private fun side(part: Part, face: Face): Int {
            var min = Float.POSITIVE_INFINITY
            var max = Float.NEGATIVE_INFINITY
            val points = part.points
            for (index in 0 until points.size / POINT) {
                val distance = face.distance(points, index * POINT)
                distances[index] = distance
                if (distance < min) min = distance
                if (distance > max) max = distance
            }
            if (min >= -EPSILON) return if (max <= EPSILON) ON else FRONT
            return if (max <= EPSILON) BACK else SPLIT
        }

        /** Cuts [part] where its [distances] change their sign. */
        private fun split(part: Part, inFront: ArrayList<Part>, behind: ArrayList<Part>) {
            val points = part.points
            val count = points.size / POINT
            var frontSize = 0
            var backSize = 0
            var a = (count - 1) * POINT
            var da = distances[count - 1]
            for (index in 0 until count) {
                val b = index * POINT
                val db = distances[index]
                if ((da > EPSILON && db < -EPSILON) || (da < -EPSILON && db > EPSILON)) {
                    val t = da / (da - db)
                    for (channel in 0 until POINT) {
                        val value = points[a + channel] + t * (points[b + channel] - points[a + channel])
                        front[frontSize + channel] = value
                        back[backSize + channel] = value
                    }
                    frontSize += POINT
                    backSize += POINT
                }
                if (db >= -EPSILON) {
                    points.copyInto(front, frontSize, b, b + POINT)
                    frontSize += POINT
                }
                if (db <= EPSILON) {
                    points.copyInto(back, backSize, b, b + POINT)
                    backSize += POINT
                }
                a = b
                da = db
            }
            if (frontSize >= 3 * POINT) inFront += Part(part.face, front.copyOf(frontSize), false)
            if (backSize >= 3 * POINT) behind += Part(part.face, back.copyOf(backSize), false)
        }

        /** Parts on one plane keep the order of their faces. */
        private fun emit(parts: List<Part>) {
            if (parts.size == 1) return emit(parts[0])
            for ((index, part) in parts.flatMap { part -> part.face.indices.map { Pair(it, part) } }.sortedBy { it.first }) emit(index, part)
        }

        private fun emit(part: Part) {
            val indices = part.face.indices
            if (indices.size == 1) return emit(part.face.index, part)
            for (index in indices) emit(index, part)
        }

        /** An uncut face as it is, a cut one as a fan of quads. */
        private fun emit(face: Int, part: Part) {
            if (part.whole) {
                output += Piece(face, null)
                return
            }
            val points = part.points
            val last = points.size / POINT - 1
            for (index in 1 until last step 2) {
                val piece = FloatArray(4 * POINT)
                points.copyInto(piece, 0, 0, POINT)
                points.copyInto(piece, POINT, index * POINT, (index + 2) * POINT)
                val end = minOf(index + 2, last) * POINT
                points.copyInto(piece, 3 * POINT, end, end + POINT)
                output += Piece(face, piece)
            }
        }
    }

    companion object {
        private const val EPSILON = 1.0e-4f

        /** The width on screen in pixels up to which a face is a line. */
        private const val EDGE_ON = 1.0e-5f

        /** x, y, z and the weights of the four corners. */
        const val POINT = 7

        /** Every cut adds at most one point to a convex part. */
        private const val MAX_POINTS = 1024

        /** How many of the largest faces are tried for a node of a new tree and of a remembered tree whose face is not there. */
        private const val FIRST_CANDIDATES = 24
        private const val CANDIDATES = 4

        /** How much unevenness one split is worth. */
        private const val SPLIT_COST = 3

        /** How many pieces a small tree may grow by before it is searched again. */
        private const val SLACK = 16

        private const val ON = 0
        private const val FRONT = 1
        private const val BACK = 2
        private const val SPLIT = 3

        /** The face number [index] with its plane by Newell's method, null if it covers nothing on screen. */
        private fun part(index: Int, positions: FloatArray): Part? {
            var x = 0.0f; var y = 0.0f; var z = 0.0f
            var cx = 0.0f; var cy = 0.0f; var cz = 0.0f
            var length = 0.0f
            for (vertex in 0 until 4) {
                val a = vertex * 3
                val b = (a + 3) % 12
                x += (positions[a + 1] - positions[b + 1]) * (positions[a + 2] + positions[b + 2])
                y += (positions[a + 2] - positions[b + 2]) * (positions[a] + positions[b])
                z += (positions[a] - positions[b]) * (positions[a + 1] + positions[b + 1])
                cx += positions[a]; cy += positions[a + 1]; cz += positions[a + 2]
                length += abs(positions[b] - positions[a]) + abs(positions[b + 1] - positions[a + 1])
            }
            if (abs(z) <= length * EDGE_ON) return null
            val area = sqrt(x * x + y * y + z * z)
            val face = Face(index, area, x / area, y / area, z / area, -(x * cx + y * cy + z * cz) / 4 / area)
            return Part(face, FloatArray(4 * POINT).also { points ->
                for (vertex in 0 until 4) {
                    positions.copyInto(points, vertex * POINT, vertex * 3, vertex * 3 + 3)
                    points[vertex * POINT + 3 + vertex] = 1.0f
                }
            }, true)
        }
    }
}
