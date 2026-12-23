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

import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DepthTreeTest {

    private fun face(vararg points: Float) = points

    /** The faces of a box around ([x], [y], [z]) with the half sizes [w], [h], [d], turned about Y and X. */
    private fun box(x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, yaw: Float, pitch: Float): List<FloatArray> {
        fun corner(sx: Int, sy: Int, sz: Int): List<Float> {
            val px = sx * w; val py = sy * h; val pz = sz * d
            val rx = px * cos(yaw) + pz * sin(yaw)
            val rz = pz * cos(yaw) - px * sin(yaw)
            return listOf(x + rx, y + py * cos(pitch) - rz * sin(pitch), z + py * sin(pitch) + rz * cos(pitch))
        }
        val signs = listOf(Pair(-1, -1), Pair(1, -1), Pair(1, 1), Pair(-1, 1))
        return List(6) { side ->
            val s = if (side % 2 == 0) -1 else 1
            signs.flatMap { (a, b) -> if (side < 2) corner(s, a, b) else if (side < 4) corner(a, s, b) else corner(a, b, s) }.toFloatArray()
        }
    }

    private fun corners(face: FloatArray) = List(4) { face.copyOfRange(it * 3, it * 3 + 3) }

    private fun points(piece: FloatArray) = List(4) { piece.copyOfRange(it * DepthTree.POINT, (it + 1) * DepthTree.POINT) }

    private fun DepthTree.pieces(faces: List<FloatArray>) = sort(faces).map { Pair(it.face, it.points?.let(::points) ?: corners(faces[it.face])) }

    private fun whole(faces: List<FloatArray>) = faces.mapIndexed { index, face -> Pair(index, corners(face)) }

    /** The faces covering ([x], [y]) in draw order, null if the point is too close to an edge to tell. */
    private fun covering(pieces: List<Pair<Int, List<FloatArray>>>, x: Float, y: Float): List<Int>? {
        val faces = ArrayList<Int>()
        for ((face, points) in pieces) {
            var positive = true
            var negative = true
            for ((index, a) in points.withIndex()) {
                val b = points[(index + 1) % points.size]
                val dx = b[0] - a[0]; val dy = b[1] - a[1]
                val length = maxOf(abs(dx), abs(dy))
                if (length == 0.0f) continue
                val side = (dx * (y - a[1]) - dy * (x - a[0])) / length
                if (side < EDGE) positive = false
                if (side > -EDGE) negative = false
                if (abs(side) < EDGE && x in minOf(a[0], b[0]) - EDGE..maxOf(a[0], b[0]) + EDGE && y in minOf(a[1], b[1]) - EDGE..maxOf(a[1], b[1]) + EDGE) return null
            }
            if (positive || negative) faces += face
        }
        return faces
    }

    private fun depth(face: FloatArray, x: Float, y: Float): Double {
        val (a, b, c) = corners(face).map { point -> DoubleArray(3) { point[it].toDouble() } }
        val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
        val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
        val nz = ux * vy - uy * vx
        return a[2] - ((uy * vz - uz * vy) * (x - a[0]) + (uz * vx - ux * vz) * (y - a[1])) / nz
    }

    /** How many of [count] random points were told; every one shows [faces] back to front. */
    private fun check(faces: List<FloatArray>, pieces: List<Pair<Int, List<FloatArray>>>, random: Random, count: Int): Int {
        var checked = 0
        repeat(count) {
            val x = random.nextFloat() * 40.0f
            val y = random.nextFloat() * 40.0f
            val expected = covering(whole(faces), x, y)?.sortedBy { depth(faces[it], x, y) } ?: return@repeat
            val drawn = covering(pieces, x, y) ?: return@repeat
            if (expected.zipWithNext().any { (a, b) -> depth(faces[b], x, y) - depth(faces[a], x, y) <= 0.05 }) return@repeat
            assertEquals(expected, drawn)
            checked++
        }
        return checked
    }

    @Test
    fun `every point shows its faces back to front while the boxes move`() {
        val random = Random(7)
        var checked = 0
        repeat(10) {
            val tree = DepthTree()
            fun size() = 2.0f + random.nextFloat() * 14.0f
            val boxes = List(8) { floatArrayOf(random.nextFloat() * 40.0f, random.nextFloat() * 40.0f, random.nextFloat() * 20.0f, size(), size(), size(), random.nextFloat() * 6.0f, random.nextFloat() * 6.0f) }
            for (frame in 0 until 12) {
                val turn = if (frame < 8) frame * 0.02f else frame * 0.7f
                val faces = boxes.flatMapIndexed { index, (x, y, z, w, h) -> val box = boxes[index]; box(x, y, z, w, h, box[5], box[6] + turn * (index % 3), box[7] - turn) }
                checked += check(faces, tree.pieces(faces), random, 100)
            }
        }
        assertTrue(checked > 4000, "$checked")
    }

    @Test
    fun `every point shows its faces back to front while some boxes stand still`() {
        val random = Random(11)
        var checked = 0
        repeat(10) {
            val tree = DepthTree()
            fun size() = 2.0f + random.nextFloat() * 14.0f
            val boxes = List(8) { floatArrayOf(random.nextFloat() * 40.0f, random.nextFloat() * 40.0f, random.nextFloat() * 20.0f, size(), size(), size(), random.nextFloat() * 6.0f, random.nextFloat() * 6.0f) }
            for (frame in 0 until 40) {
                // the first boxes stand still from the start, one of them moves once, one face lies on a plane of a still box
                val faces = boxes.flatMapIndexed { index, box ->
                    val turn = if (index >= 5) frame * 0.03f else if (index == 0 && frame >= 20) 0.5f else 0.0f
                    box(box[0], box[1], box[2], box[3], box[4], box[5], box[6] + turn, box[7] - turn)
                }
                val shared = faces[7].copyOf()
                checked += check(faces, tree.pieces(faces + listOf(shared)).filter { it.first < faces.size }, random, 60)
                val order = tree.sort(faces + listOf(shared)).map { it.face }
                if (order.contains(7)) assertTrue(order.indexOf(7) < order.indexOf(faces.size))
            }
        }
        assertTrue(checked > 4000, "$checked")
    }

    @Test
    fun `moving faces on the plane of still ones keep their order`() {
        val tree = DepthTree()
        val low = face(0.0f, 0.0f, 0.0f, 8.0f, 0.0f, 0.0f, 8.0f, 8.0f, 0.0f, 0.0f, 8.0f, 0.0f)
        fun moving(x: Float) = face(x, 2.0f, 0.0f, x + 5.0f, 2.0f, 0.0f, x + 5.0f, 7.0f, 0.0f, x, 7.0f, 0.0f)
        for (frame in 0 until 30) assertEquals(listOf(0, 1, 2, 3), tree.sort(listOf(moving(frame * 0.1f), low, moving(frame * 0.2f), low.copyOf())).map { it.face })
    }

    @Test
    fun `a model turned past its own faces needs no more pieces`() {
        val tree = DepthTree()
        fun faces(yaw: Float) = box(10.0f, 10.0f, 10.0f, 5.0f, 6.0f, 7.0f, yaw, 0.3f) + box(10.0f, 10.0f, 10.0f, 7.0f, 5.0f, 6.0f, yaw, 0.3f)
        val first = tree.sort(faces(0.2f)).size
        for (step in 1 until 60) assertTrue(tree.sort(faces(0.2f + step * 0.1f)).size <= first + first / 4 + 16)
    }

    @Test
    fun `unchanged faces keep their pieces`() {
        val tree = DepthTree()
        val faces = box(10.0f, 10.0f, 10.0f, 5.0f, 6.0f, 7.0f, 0.4f, 0.3f) + box(12.0f, 11.0f, 9.0f, 5.0f, 6.0f, 7.0f, 1.4f, 0.8f)
        val pieces = tree.sort(faces)
        assertSame(pieces, tree.sort(faces.map { it.copyOf() }))
        assertNotSame(pieces, tree.sort(faces.map { face -> face.copyOf().also { it[2] += 0.5f } }))
        assertNotSame(pieces, tree.sort(faces.dropLast(1)))
    }

    @Test
    fun `faces on one plane keep their order, cut or not`() {
        val low = face(0.0f, 0.0f, 0.0f, 8.0f, 0.0f, 0.0f, 8.0f, 8.0f, 0.0f, 0.0f, 8.0f, 0.0f)
        val part = face(2.0f, 2.0f, 0.0f, 9.0f, 2.0f, 0.0f, 9.0f, 7.0f, 0.0f, 2.0f, 7.0f, 0.0f)
        assertEquals(listOf(0, 1, 2, 3), DepthTree().sort(listOf(low, part, low.copyOf(), part.copyOf())).map { it.face })
        assertEquals(listOf(0, 1, 2, 3), DepthTree().sort(listOf(part, low, part.copyOf(), low.copyOf())).map { it.face })

        val crossing = face(4.0f, 0.0f, -4.0f, 5.0f, 0.0f, 4.0f, 5.0f, 8.0f, 4.0f, 4.0f, 8.0f, -4.0f)
        val faces = listOf(low, crossing, part, low.copyOf(), part.copyOf())
        val pieces = DepthTree().pieces(faces)
        assertEquals(listOf(0, 2, 3, 4), covering(pieces, 3.0f, 4.1f))
        assertEquals(listOf(1, 0, 2, 3, 4), covering(pieces, 4.25f, 4.1f))
        assertEquals(listOf(0, 2, 3, 4, 1), covering(pieces, 4.75f, 4.1f))
    }

    @Test
    fun `the corner weights of a cut give its points`() {
        val faces = box(10.0f, 10.0f, 10.0f, 5.0f, 6.0f, 7.0f, 0.4f, 0.3f) + box(12.0f, 11.0f, 9.0f, 5.0f, 6.0f, 7.0f, 1.4f, 0.8f)
        val pieces = DepthTree().sort(faces).filter { it.points != null }
        assertTrue(pieces.isNotEmpty())
        for (piece in pieces) for (point in points(piece.points!!)) for (axis in 0 until 3) {
            assertEquals(point[axis], (0 until 4).map { point[3 + it] * faces[piece.face][it * 3 + axis] }.sum(), 1.0e-3f)
        }
    }

    @Test
    fun `edge-on faces are left out`() {
        val edge = face(1.0f, 0.0f, 0.0f, 1.0f, 8.0f, 0.0f, 1.0f, 8.0f, 8.0f, 1.0f, 0.0f, 8.0f)
        val flat = face(0.0f, 0.0f, 4.0f, 8.0f, 0.0f, 4.0f, 8.0f, 8.0f, 4.0f, 0.0f, 8.0f, 4.0f)
        assertEquals(1, DepthTree().sort(listOf(edge, flat)).single().face)
    }

    private companion object {
        const val EDGE = 0.01f
    }
}
