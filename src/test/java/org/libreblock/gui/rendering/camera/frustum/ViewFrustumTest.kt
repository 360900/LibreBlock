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

package org.libreblock.gui.rendering.camera.frustum

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.MatrixHandler
import org.libreblock.gui.rendering.camera.frustum.FrustumResults.*
import java.math.BigDecimal
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class ViewFrustumTest {
    private val cube = ViewFrustum.calculate(Mat4f())
    private val above = Math.nextUp(1.0f)

    private fun ViewFrustum.contains(min: FloatArray, max: FloatArray, full: Boolean) =
        containsBox(min[0].toDouble(), min[1].toDouble(), min[2].toDouble(), max[0].toDouble(), max[1].toDouble(), max[2].toDouble(), 0.0, 0.0, 0.0, full)

    private fun ViewFrustum.box(min: FloatArray, max: FloatArray): FrustumResults {
        val result = contains(min, max, true)
        // full must only refine the result
        val coarse = if (result == OUTSIDE) OUTSIDE else PARTLY_INSIDE
        assertEquals(coarse, contains(min, max, false))
        return result
    }

    private fun ViewFrustum.box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) = box(floatArrayOf(x0, y0, z0), floatArrayOf(x1, y1, z1))
    private fun ViewFrustum.point(x: Float, y: Float, z: Float) = box(x, y, z, x, y, z)

    /** All directions from the center to faces (one axis), edges (two) and corners (three). */
    private fun directions(test: (IntArray) -> Unit) {
        for (x in -1..1) for (y in -1..1) for (z in -1..1) if (x != 0 || y != 0 || z != 0) test(intArrayOf(x, y, z))
    }

    private fun boxAt(direction: IntArray, start: Float): FrustumResults {
        val min = FloatArray(3) { if (direction[it] == 0) -0.5f else if (direction[it] > 0) start else -3.0f }
        val max = FloatArray(3) { if (direction[it] == 0) 0.5f else if (direction[it] > 0) 3.0f else -start }
        return cube.box(min, max)
    }

    @Test
    fun `touching boxes`() = directions { assertEquals(PARTLY_INSIDE, boxAt(it, 1.0f), it.joinToString()) }

    @Test
    fun `boxes just apart`() = directions { assertEquals(OUTSIDE, boxAt(it, above), it.joinToString()) }

    @Test
    fun `full and partly`() {
        assertEquals(FULLY_INSIDE, cube.box(-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f))
        assertEquals(FULLY_INSIDE, cube.box(-1.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f))
        assertEquals(PARTLY_INSIDE, cube.box(-5.0f, -5.0f, -5.0f, 5.0f, 5.0f, 5.0f))
        for (axis in 0 until 3) {
            assertEquals(PARTLY_INSIDE, cube.box(FloatArray(3) { -1.0f }, FloatArray(3) { if (it == axis) above else 1.0f }))
            assertEquals(PARTLY_INSIDE, cube.box(FloatArray(3) { if (it == axis) -above else -1.0f }, FloatArray(3) { 1.0f }))
        }
        assertEquals(FULLY_INSIDE, cube.point(0.0f, 0.0f, 0.0f))
        assertEquals(FULLY_INSIDE, cube.point(1.0f, -1.0f, 1.0f))
        assertEquals(OUTSIDE, cube.point(above, 0.0f, 0.0f))
    }

    @Test
    fun `translated cube`() {
        val moved = cube.translated(100.0f, -50.0f, 7.0f)
        assertEquals(FULLY_INSIDE, moved.box(99.0f, -51.0f, 6.0f, 101.0f, -49.0f, 8.0f))
        assertEquals(PARTLY_INSIDE, moved.box(101.0f, -49.0f, 8.0f, 102.0f, -48.0f, 9.0f))
        assertEquals(OUTSIDE, moved.box(Math.nextUp(101.0f), -51.0f, 6.0f, 102.0f, -49.0f, 8.0f))
        assertEquals(OUTSIDE, moved.point(0.0f, 0.0f, 0.0f))
        assertEquals(FULLY_INSIDE, cube.point(0.0f, 0.0f, 0.0f))
        assertEquals(FULLY_INSIDE, moved.translated(-100.0f, 50.0f, -7.0f).box(-1.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f))
    }

    @Test
    fun `NaN never hides`() {
        for (index in 0 until 6) {
            val bounds = FloatArray(6) { if (it == index) Float.NaN else 5.0f }
            assertEquals(PARTLY_INSIDE, cube.box(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]))
        }
    }

    @Test
    fun `unusable matrices never hide`() {
        for (value in floatArrayOf(0.0f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val matrix = Mat4f(value, value, value, value, value, value, value, value, value, value, value, value, value, value, value, value)
            val frustum = ViewFrustum.calculate(matrix)
            for (tested in arrayOf(frustum, frustum.translated(1.0f, 2.0f, 3.0f))) {
                assertNotEquals(OUTSIDE, tested.box(1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f))
                assertNotEquals(OUTSIDE, tested.point(-700.0f, 0.0f, 0.0f))
            }
        }
    }

    private class Camera(random: Random) {
        val yaw = random.nextDouble(Math.PI * 2)
        val pitch = random.nextDouble(-1.5, 1.5)
        val front = doubleArrayOf(sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch))
        val far = random.nextDouble(50.0, 1000.0).toFloat()
        private val window = random.nextDouble(30.0, 110.0).toFloat() to Vec2f(random.nextInt(300, 3000), random.nextInt(300, 2000))
        private val view = CameraUtil.lookAt(Vec3f.EMPTY, Vec3f(front[0].toFloat(), front[1].toFloat(), front[2].toFloat()), Vec3f(0.0f, 1.0f, 0.0f))
        val matrix = MatrixHandler.cullingProjection(window.first, window.second, far) * view
        val frustum = ViewFrustum.calculate(matrix)

        /** Not normalized: x, y, z, offset. */
        val planes = Array(6) { plane -> DoubleArray(4) { matrix[3, it].toDouble() + (if (plane % 2 == 0) 1.0 else -1.0) * matrix[plane / 2, it] } }
        val lengths = DoubleArray(6) { sqrt(planes[it][0] * planes[it][0] + planes[it][1] * planes[it][1] + planes[it][2] * planes[it][2]) }

        fun distance(plane: Int, x: Double, y: Double, z: Double) = planes[plane].let { it[0] * x + it[1] * y + it[2] * z + it[3] } / lengths[plane]
        fun distance(plane: Int, point: FloatArray) = distance(plane, point[0].toDouble(), point[1].toDouble(), point[2].toDouble())
        fun inside(point: FloatArray) = planes.indices.all { distance(it, point) >= 0.0 }

        /** Without any rounding. */
        fun insideExact(point: FloatArray) = planes.indices.all { plane ->
            var sum = BigDecimal.ZERO
            for (column in 0 until 4) {
                val w = BigDecimal(matrix[3, column].toDouble())
                val clip = BigDecimal(matrix[plane / 2, column].toDouble())
                val element = if (plane % 2 == 0) w + clip else w - clip
                sum += if (column == 3) element else element * BigDecimal(point[column].toDouble())
            }
            sum.signum() >= 0
        }

        fun ahead(random: Random): FloatArray {
            val distance = random.nextDouble(1.0, far * 0.9)
            return FloatArray(3) { (front[it] * distance).toFloat() }
        }
    }

    private fun Random.point(reach: Double) = FloatArray(3) { nextDouble(-reach, reach).toFloat() }

    @Test
    fun `boxes with a visible point are never outside`() {
        val random = Random(1)
        var visible = 0
        repeat(300) {
            val camera = Camera(random)
            repeat(500) {
                val point = random.point(camera.far.toDouble())
                val size = if (random.nextBoolean()) 2.0 else 40.0
                val min = FloatArray(3) { axis -> (point[axis] - random.nextDouble(size)).toFloat() }
                val max = FloatArray(3) { axis -> (point[axis] + random.nextDouble(size)).toFloat() }
                if (camera.inside(point)) {
                    visible++
                    assertNotEquals(OUTSIDE, camera.frustum.box(point, point))
                    assertNotEquals(OUTSIDE, camera.frustum.box(min, max))
                }
            }
        }
        assertTrue(visible > 1000, "$visible")
    }

    @Test
    fun `last visible points at the surface`() {
        val random = Random(2)
        var checked = 0
        repeat(300) {
            val camera = Camera(random)
            repeat(20) {
                var inner = camera.ahead(random)
                var outer = random.point(camera.far * 3.0)
                if (camera.inside(inner) && !camera.inside(outer)) {
                    repeat(40) {
                        val middle = FloatArray(3) { axis -> ((inner[axis].toDouble() + outer[axis]) / 2.0).toFloat() }
                        if (camera.inside(middle)) inner = middle else outer = middle
                    }
                    if (camera.insideExact(inner)) {
                        checked++
                        assertNotEquals(OUTSIDE, camera.frustum.box(inner, inner))
                        // only this corner reaches the plane
                        val plane = camera.planes[(0 until 6).minBy { camera.distance(it, inner) }]
                        val min = FloatArray(3) { axis -> if (plane[axis] > 0.0) inner[axis] - 16.0f else inner[axis] }
                        val max = FloatArray(3) { axis -> if (plane[axis] > 0.0) inner[axis] else inner[axis] + 16.0f }
                        assertEquals(PARTLY_INSIDE, camera.frustum.box(min, max))
                    }
                }
            }
        }
        assertTrue(checked > 3000, "$checked")
    }

    /** Compares with the distances of all corners; [frustum] is the one of [camera] translated by [move]. */
    private fun checkCorners(camera: Camera, frustum: ViewFrustum, move: FloatArray, min: FloatArray, max: FloatArray, counts: IntArray) {
        var beyond = false
        var inside = true
        var leaves = false
        for (plane in 0 until 6) {
            val distances = DoubleArray(8) { corner ->
                val position = DoubleArray(3) { axis -> (if ((corner shr axis) and 1 == 0) min[axis] else max[axis]).toDouble() - move[axis] }
                camera.distance(plane, position[0], position[1], position[2])
            }
            if (distances.max() < -NOISE) beyond = true
            if (distances.min() < NOISE) inside = false
            if (distances.min() < -NOISE) leaves = true
        }
        val result = frustum.box(min, max)
        if (beyond) {
            assertEquals(OUTSIDE, result)
            counts[0]++
        } else if (inside) {
            assertEquals(FULLY_INSIDE, result)
            counts[1]++
        } else if (leaves) {
            assertNotEquals(FULLY_INSIDE, result)
            counts[2]++
        }
    }

    @Test
    fun `boxes beyond a plane are outside and boxes within all are full`() {
        val random = Random(3)
        val counts = IntArray(3)
        repeat(300) {
            val camera = Camera(random)
            val move = random.point(300.0)
            val moved = camera.frustum.translated(move[0], move[1], move[2])
            repeat(200) { run ->
                val min = if (run % 2 == 0) random.point(camera.far.toDouble()) else camera.ahead(random)
                val max = FloatArray(3) { axis -> min[axis] + random.nextDouble(20.0).toFloat() }
                checkCorners(camera, camera.frustum, FloatArray(3), min, max, counts)
                for (axis in 0 until 3) {
                    min[axis] += move[axis]
                    max[axis] += move[axis]
                }
                checkCorners(camera, moved, move, min, max, counts)
            }
        }
        assertTrue(counts.all { it > 1000 }, counts.joinToString())
    }

    private fun matrixOf(vararg rows: Float): Mat4f {
        val matrix = Mat4f(
            rows[0], rows[1], rows[2], rows[3],
            rows[4], rows[5], rows[6], rows[7],
            rows[8], rows[9], rows[10], rows[11],
            rows[12], rows[13], rows[14], rows[15],
        )
        for (index in rows.indices) assertEquals(rows[index], matrix[index / 4, index % 4])
        return matrix
    }

    @Test
    fun `swapped bounds`() {
        // the first one lies in the plane w - x = 0 and within all others, the second reaches out of the cube
        val flat = ViewFrustum.calculate(Mat4f(1.0f, 0.25f, 1.0f, 1.0f))
        assertEquals(FULLY_INSIDE, flat.box(1.0f, 3.0f, 0.0f, 1.0f, -3.0f, 0.0f))
        assertEquals(PARTLY_INSIDE, cube.box(-0.5f, -0.5f, -0.5f, 1.5f, -2.5f, 1.5f))

        for (swapped in 0 until 8) {
            fun swappedBox(from: Float, to: Float) = cube.box(
                FloatArray(3) { if ((swapped shr it) and 1 == 0) from else to },
                FloatArray(3) { if ((swapped shr it) and 1 == 0) to else from },
            )
            assertEquals(FULLY_INSIDE, swappedBox(-1.0f, 1.0f), "$swapped")
            assertEquals(PARTLY_INSIDE, swappedBox(-1.0f, above), "$swapped")
            assertEquals(PARTLY_INSIDE, swappedBox(1.0f, 3.0f), "$swapped")
            assertEquals(OUTSIDE, swappedBox(above, 3.0f), "$swapped")
        }
    }

    @Test
    fun `far translation on one axis keeps the others exact`() {
        for (axis in 0 until 3) {
            val move = FloatArray(3) { if (it == axis) 2.0E7f else 0.0f }
            val moved = cube.translated(move[0], move[1], move[2])
            for (other in 0 until 3) {
                if (other == axis) continue
                val point = move.copyOf()
                for (sign in floatArrayOf(-1.0f, 1.0f)) {
                    point[other] = sign
                    assertEquals(FULLY_INSIDE, moved.box(point, point))
                    point[other] = sign * above
                    assertEquals(OUTSIDE, moved.box(point, point))
                    assertEquals(PARTLY_INSIDE, moved.box(move, point))
                }
            }
        }
    }

    @Test
    fun `translations add up exactly`() {
        // the sum does not fit into a double
        val tiny = 1.0f / (1 shl 30)
        val moved = cube.translated(2.0E7f, 0.0f, 0.0f).translated(tiny, 0.0f, 0.0f)
        assertEquals(PARTLY_INSIDE, moved.box(2.0E7f, 0.0f, 0.0f, 2.0E7f + 2.0f, 0.0f, 0.0f))
        val back = moved.translated(-2.0E7f, 0.0f, 0.0f)
        assertEquals(OUTSIDE, back.point(-1.0f, 0.0f, 0.0f))
        assertEquals(FULLY_INSIDE, back.point(1.0f, 0.0f, 0.0f))
        val same = back.translated(-tiny, 0.0f, 0.0f)
        assertEquals(FULLY_INSIDE, same.box(-1.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f))
        assertEquals(OUTSIDE, same.point(above, 0.0f, 0.0f))
        assertEquals(OUTSIDE, same.point(-above, 0.0f, 0.0f))
    }

    @Test
    fun `unusable planes do not cover up others`() {
        // clip x = x + 1 and w = x, so w - clip x = -1 everywhere
        val frustum = ViewFrustum.calculate(
            matrixOf(
                1.0f, 0.0f, 0.0f, 1.0f,
                0.0f, 1.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 1.0f, 0.0f,
                1.0f, 0.0f, 0.0f, 0.0f,
            )
        )
        assertEquals(OUTSIDE, frustum.box(-1.0f, -2.0f, -2.0f, -1.0f, 2.0f, 2.0f))
        assertEquals(PARTLY_INSIDE, frustum.point(1.0f, 0.0f, 0.0f)) // never fully

        for (value in floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            for (row in 0 until 3) for (column in 0 until 4) {
                val broken = ViewFrustum.calculate(matrixOf(*FloatArray(16) { if (it == row * 4 + column) value else if (it % 5 == 0) 1.0f else 0.0f }))
                assertEquals(PARTLY_INSIDE, broken.point(0.0f, 0.0f, 0.0f))
                for (axis in 0 until 3) {
                    val point = FloatArray(3) { if (it == axis) 5.0f else 0.0f }
                    val expected = if (axis == row) PARTLY_INSIDE else OUTSIDE
                    assertEquals(expected, broken.box(point, point), "$value $row $column $axis")
                }
            }
        }
    }

    @Test
    fun `planes without direction`() {
        // z = 0, w = 1: both planes of z are always fulfilled
        val open = ViewFrustum.calculate(Mat4f(1.0f, 1.0f, 0.0f, 1.0f))
        assertEquals(FULLY_INSIDE, open.box(-1.0f, -1.0f, -1.0E30f, 1.0f, 1.0f, 1.0E30f))
        assertEquals(OUTSIDE, open.point(above, 0.0f, 0.0f))
        // everything has the value 0
        assertEquals(FULLY_INSIDE, ViewFrustum.calculate(Mat4f(0.0f)).point(5.0f, 5.0f, 5.0f))
        // w = -1: no point is visible
        val broken = ViewFrustum.calculate(Mat4f(0.0f, 0.0f, 0.0f, -1.0f))
        assertEquals(PARTLY_INSIDE, broken.point(0.0f, 0.0f, 0.0f))
    }

    @Test
    fun `undefined translations never hide`() {
        for (value in floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            for (axis in 0 until 3) {
                val move = FloatArray(3) { if (it == axis) value else 0.0f }
                val moved = cube.translated(move[0], move[1], move[2])
                for (frustum in arrayOf(moved, moved.translated(1.0f, 2.0f, 3.0f), moved.translated(-move[0], -move[1], -move[2]))) {
                    assertEquals(PARTLY_INSIDE, frustum.point(0.0f, 0.0f, 0.0f))
                    assertEquals(PARTLY_INSIDE, frustum.point(700.0f, 700.0f, 700.0f))
                }
            }
        }
    }

    @Test
    fun `many translations with parts of very different size`() {
        // the exact position needs far more bits than a double has
        val moves = listOf(3.0E30f, 1.0f, -7.0E-20f, 1.1E15f, 5.0E-39f, -3.0E30f, -1.1E15f, -5.0E-39f)
        val moved = moves.fold(cube) { frustum, move -> frustum.translated(move, 0.0f, move) }
        // the planes are at 2 - 7e-20 and -7e-20
        assertEquals(OUTSIDE, moved.box(2.0f, 0.0f, 0.0f, 3.0f, 0.0f, 0.0f))
        assertEquals(PARTLY_INSIDE, moved.box(Math.nextDown(2.0f), 0.0f, 0.0f, 3.0f, 0.0f, 0.0f))
        assertEquals(FULLY_INSIDE, moved.point(0.0f, 0.0f, 0.0f))
        assertEquals(FULLY_INSIDE, moved.point(1.0f, 0.0f, 1.0f))
        val back = moved.translated(7.0E-20f, 0.0f, 7.0E-20f)
        assertEquals(FULLY_INSIDE, back.box(0.0f, -1.0f, 0.0f, 2.0f, 1.0f, 2.0f))
        assertEquals(OUTSIDE, back.point(Math.nextUp(2.0f), 0.0f, 1.0f))
    }

    @Test
    fun `positions in double around an origin`() {
        val origin = doubleArrayOf(1.0E7 + 0.1, -0.3, 1.0E-20)
        fun around(volume: ViewFrustum, min: Double, max: Double, axis: Int): FrustumResults {
            val from = DoubleArray(3) { origin[it] + if (it == axis) min else -0.25 }
            val to = DoubleArray(3) { origin[it] + if (it == axis) max else 0.25 }
            return volume.containsBox(from[0], from[1], from[2], to[0], to[1], to[2], origin[0], origin[1], origin[2], true)
        }
        // planes at 1/3, the nearest float of 0.33333333 is beyond them; at 1e7 a double has steps of 1.9e-9
        val third = ViewFrustum.calculate(Mat4f(3.0f, 3.0f, 3.0f, 1.0f))
        for (axis in 0 until 3) for (sign in doubleArrayOf(-1.0, 1.0)) {
            assertEquals(PARTLY_INSIDE, around(third, sign * 0.33333333, sign, axis))
            assertEquals(PARTLY_INSIDE, around(third, sign, sign * 0.33333333, axis))
            assertEquals(OUTSIDE, around(third, sign * 0.33333334, sign, axis))
            assertEquals(FULLY_INSIDE, around(third, 0.0, sign * 0.33333333, axis))
            assertEquals(PARTLY_INSIDE, around(third, 0.0, sign * 0.33333334, axis))
        }
    }

    @Test
    fun `positions in double without a usable size`() {
        fun point(volume: ViewFrustum, value: Double, origin: Double = 0.0) = volume.containsBox(value, value, value, value, value, value, origin, origin, origin, true)
        // only 0 is visible
        val slit = ViewFrustum.calculate(Mat4f(1.0f, 1.0f, 1.0f, 0.0f))
        assertEquals(FULLY_INSIDE, point(slit, 0.0))
        assertEquals(FULLY_INSIDE, point(slit, 1.0E300, 1.0E300))
        // 0 is not further away than a float can tell
        assertNotEquals(OUTSIDE, point(slit, Double.MIN_VALUE))
        assertEquals(OUTSIDE, point(slit, 1.0E-20))
        for (value in doubleArrayOf(1.0E300, -1.0E300, Double.MAX_VALUE)) assertEquals(OUTSIDE, point(cube, value))
        for (value in doubleArrayOf(Double.NaN, Double.POSITIVE_INFINITY)) assertEquals(PARTLY_INSIDE, point(cube, value, value))
        assertEquals(PARTLY_INSIDE, cube.containsBox(5.0, 5.0, 5.0, 6.0, 6.0, 6.0, Double.NaN, 0.0, 0.0, true))
    }

    @Test
    fun `sizes close to the largest double`() {
        val half = Double.MAX_VALUE / 2.0
        for (size in doubleArrayOf(1.0E160, half, Double.MAX_VALUE)) for (axis in 0 until 3) for (full in arrayOf(false, true)) {
            val name = "$size $axis $full"
            fun box(volume: ViewFrustum, from: Double, to: Double, other: Double): FrustumResults {
                val min = DoubleArray(3) { if (it == axis) from else other - 0.5 }
                val max = DoubleArray(3) { if (it == axis) to else other + 0.5 }
                return volume.containsBox(min[0], min[1], min[2], max[0], max[1], max[2], 0.0, 0.0, 0.0, full)
            }
            for (volume in arrayOf(cube, cube.translated(0.25f, 0.25f, 0.25f))) {
                assertEquals(PARTLY_INSIDE, box(volume, -size, size, 0.0), name)
                assertEquals(PARTLY_INSIDE, box(volume, size, -size, 0.0), name)
                assertEquals(PARTLY_INSIDE, box(volume, -size, 0.0, 0.0), name)
                assertEquals(OUTSIDE, box(volume, -size, size, 5.0), name)
                assertEquals(OUTSIDE, box(volume, size / 2.0, size, 0.0), name)
            }
        }
    }

    @Test
    fun `full containment of positions in double matches exact numbers`() {
        val random = Random(7)
        val counts = IntArray(2)
        repeat(4000) {
            val matrix = matrixOf(*FloatArray(16) { if (it == 15) 1.0f else if (it % 4 == 3) 0.0f else random.nextDouble(-1.0, 1.0).toFloat() })
            val move = random.point(4.0)
            val frustum = ViewFrustum.calculate(matrix).translated(move[0], move[1], move[2])
            // far away the steps of a double are larger than the error bound, close they are not
            val reach = if (random.nextBoolean()) 4.0 else 3.0E7
            val origin = DoubleArray(3) { random.nextDouble(-reach, reach) }

            fun value(plane: Int, position: DoubleArray): BigDecimal {
                val sign = BigDecimal(if (plane % 2 == 0) 1 else -1)
                var value = BigDecimal(matrix[3, 3].toDouble()) + sign * BigDecimal(matrix[plane / 2, 3].toDouble())
                for (axis in 0 until 3) {
                    val element = BigDecimal(matrix[3, axis].toDouble()) + sign * BigDecimal(matrix[plane / 2, axis].toDouble())
                    value += element * (BigDecimal(position[axis]) - BigDecimal(origin[axis]) - BigDecimal(move[axis].toDouble()))
                }
                return value
            }

            // from the center, which is visible, to the last double before a plane or the first one behind it
            val target = DoubleArray(3) { origin[it] + random.nextDouble(-40.0, 40.0) }
            var inner = DoubleArray(3) { origin[it] + move[it] }
            if ((0 until 6).any { value(it, inner).signum() < 0 }) return@repeat
            var outer = target
            repeat(60) {
                val middle = DoubleArray(3) { axis -> (inner[axis] + outer[axis]) / 2.0 }
                if ((0 until 6).all { value(it, middle).signum() >= 0 }) inner = middle else outer = middle
            }
            for (point in arrayOf(inner, outer)) {
                val inside = (0 until 6).all { value(it, point).signum() >= 0 }
                val result = frustum.containsBox(point[0], point[1], point[2], point[0], point[1], point[2], origin[0], origin[1], origin[2], true)
                assertEquals(inside, result == FULLY_INSIDE, "${point.joinToString()} ${origin.joinToString()}")
                counts[if (inside) 0 else 1]++
            }
        }
        assertTrue(counts.all { it > 1000 }, counts.joinToString())
    }

    @Test
    fun `the same volume in many threads`() {
        repeat(200) {
            val moved = cube.translated(2.0E7f, 0.0f, 0.0f).translated(1.0f / (1 shl 30), 0.0f, 0.0f)
            val start = CountDownLatch(1)
            val point = floatArrayOf(2.0E7f, 1.0f, -1.0f)
            val results = List(4) { CompletableFuture.supplyAsync { start.await(); moved.contains(point, point, true) } }
            start.countDown()
            for (result in results) assertEquals(FULLY_INSIDE, result.get())
        }
    }

    @Test
    fun `infinite bounds`() {
        val infinite = Float.POSITIVE_INFINITY
        assertEquals(PARTLY_INSIDE, cube.box(-infinite, -infinite, -infinite, infinite, infinite, infinite))
        assertEquals(PARTLY_INSIDE, cube.box(infinite, infinite, infinite, -infinite, -infinite, -infinite))
        assertEquals(PARTLY_INSIDE, cube.box(0.0f, 0.0f, 0.0f, infinite, 0.0f, 0.0f))
        assertEquals(PARTLY_INSIDE, cube.box(1.0f, -infinite, -infinite, 2.0f, infinite, infinite))
        assertEquals(OUTSIDE, cube.box(above, -infinite, -infinite, 2.0f, infinite, infinite))
    }

    @Test
    fun `smallest and largest floats`() {
        for (scale in floatArrayOf(Float.MIN_VALUE, Float.MAX_VALUE)) {
            // the same planes as those of the cube
            val scaled = ViewFrustum.calculate(Mat4f(scale))
            assertEquals(FULLY_INSIDE, scaled.box(-1.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f))
            assertEquals(OUTSIDE, scaled.point(above, 0.0f, 0.0f))
            assertEquals(OUTSIDE, scaled.point(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE))
        }
        // only x = 0 is visible
        val slit = ViewFrustum.calculate(Mat4f(1.0f, 0.0f, 0.0f, 0.0f))
        assertEquals(FULLY_INSIDE, slit.point(0.0f, 1.0f, 1.0f))
        assertEquals(OUTSIDE, slit.point(Float.MIN_VALUE, 1.0f, 1.0f))
        assertEquals(OUTSIDE, slit.point(-Float.MIN_VALUE, 1.0f, 1.0f))
    }

    @Test
    fun `later changes of the matrix have no effect`() {
        val matrix = Mat4f(1.0f, 1.0f, 1.0f, 1.0f)
        val frustum = ViewFrustum.calculate(matrix)
        matrix._0[0, 0] = 5.0f
        assertEquals(FULLY_INSIDE, frustum.box(-1.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f))
        assertEquals(OUTSIDE, frustum.point(above, 0.0f, 0.0f))
    }

    /** The definition, without any rounding: all corners at all planes. */
    private class Reference(matrix: Mat4f, moves: List<FloatArray>) {
        val planes = Array(6) { plane ->
            Array(4) { column ->
                val w = exact(matrix[3, column])
                val clip = exact(matrix[plane / 2, column])
                if (plane % 2 == 0) w + clip else w - clip
            }
        }
        val move = Array(3) { axis -> moves.fold(BigDecimal.ZERO) { sum, move -> sum + exact(move[axis]) } }

        /** Squared. */
        private val lengths = Array(6) { plane -> (0 until 3).fold(BigDecimal.ZERO) { sum, axis -> sum + planes[plane][axis].pow(2) } }
        private val usable = BooleanArray(6) { lengths[it].signum() > 0 || planes[it][3].signum() >= 0 }

        /** What the last test met: a value that is exactly zero, or not zero but lost in the rounding of floats. */
        var tie = false
        var near = false

        private fun value(plane: Int, point: FloatArray): BigDecimal {
            var value = planes[plane][3]
            for (axis in 0 until 3) value += planes[plane][axis] * (exact(point[axis]) - move[axis])
            return value
        }

        private fun magnitude(plane: Int, a: FloatArray, b: FloatArray): Double {
            var sum = abs(planes[plane][3].toDouble())
            for (axis in 0 until 3) sum += abs(planes[plane][axis].toDouble()) * (maxOf(abs(a[axis]), abs(b[axis])) + abs(move[axis].toDouble()))
            return sum
        }

        fun box(a: FloatArray, b: FloatArray): FrustumResults {
            tie = false
            near = false
            var outside = false
            var inside = usable.all { it }
            for (plane in 0 until 6) {
                if (!usable[plane]) continue
                val values = Array(8) { corner -> value(plane, FloatArray(3) { if ((corner shr it) and 1 == 0) a[it] else b[it] }) }
                val extremes = arrayOf(values.max(), values.min())
                if (extremes[0].signum() < 0) outside = true
                if (extremes[1].signum() < 0) inside = false
                if (lengths[plane].signum() == 0) continue
                for (value in extremes) {
                    if (value.signum() == 0) tie = true else if (abs(value.toDouble()) < magnitude(plane, a, b) * NEAR) near = true
                }
            }
            return if (outside) OUTSIDE else if (inside) FULLY_INSIDE else PARTLY_INSIDE
        }

        private fun exact(value: Float) = BigDecimal(value.toDouble())
    }

    private fun Random.sign() = if (nextBoolean()) 1.0f else -1.0f
    private fun Random.power(reach: Int) = 2.0.pow(nextInt(-reach, reach + 1)).toFloat()
    private fun Random.nudge(value: Float) = when (nextInt(8)) {
        0 -> Math.nextUp(value)
        1 -> Math.nextDown(value)
        else -> value
    }

    private fun Random.nextMatrix(kind: Int): Mat4f = when (kind) {
        0 -> matrixOf(*FloatArray(16) { nextInt(-2, 3).toFloat() })
        1 -> matrixOf(*FloatArray(16) { if (nextInt(3) == 0) 0.0f else sign() * power(3) })
        2 -> matrixOf(*FloatArray(16) { sign() * nextInt(4) * power(30) })
        3 -> {
            // normals with an integer length
            val rows = FloatArray(16)
            for (row in 0 until 3) {
                val normal = NORMALS.random(this)
                val scale = power(2)
                val turn = nextInt(3)
                for (axis in 0 until 3) rows[row * 4 + axis] = sign() * scale * normal[(axis + turn) % 3]
                rows[row * 4 + 3] = nextInt(-3, 4).toFloat()
            }
            rows[15] = nextInt(1, 9).toFloat()
            matrixOf(*rows)
        }
        else -> Camera(this).matrix
    }

    private fun Random.nextMoves(): List<FloatArray> {
        val moves = mutableListOf<FloatArray>()
        repeat(nextInt(3)) {
            val kind = nextInt(4)
            val move = FloatArray(3) {
                when (kind) {
                    0 -> nextInt(-8, 9) / 4.0f
                    1 -> nextInt(-10_000_000, 10_000_001) * 2.0f
                    2 -> nextInt(-3, 4) / (1 shl 30).toFloat()
                    else -> nextDouble(-300.0, 300.0).toFloat()
                }
            }
            // sometimes almost back
            if (moves.isNotEmpty() && nextBoolean()) for (axis in 0 until 3) move[axis] = move[axis] % 8.0f - moves[0][axis]
            moves += move
        }
        return moves
    }

    /** Moves the box along one axis until one of its corners is (almost) at a plane. */
    private fun Random.touch(reference: Reference, min: FloatArray, max: FloatArray) {
        val plane = DoubleArray(4).also { values -> reference.planes.random(this).forEachIndexed { index, value -> values[index] = value.toDouble() } }
        val moved = nextInt(3)
        if (plane[moved] == 0.0) return
        val inner = nextBoolean()
        var value = plane[3]
        for (axis in 0 until 3) {
            val corner = if ((plane[axis] > 0.0) == inner) max[axis] else min[axis]
            value += plane[axis] * (corner - reference.move[axis].toDouble())
        }
        val shift = value / plane[moved]
        if (abs(shift) > 1.0E30) return
        min[moved] = (min[moved] - shift).toFloat()
        max[moved] = (max[moved] - shift).toFloat()
    }

    /** Runs [test] for random volumes, their references and boxes near them, with the number of translations. */
    private fun random(seed: Int, test: (Random, ViewFrustum, Reference, FloatArray, FloatArray, Int) -> Unit) {
        val random = Random(seed)
        repeat(3000) { run ->
            val kind = run % 5
            val matrix = random.nextMatrix(kind)
            val moves = random.nextMoves()
            val frustum = moves.fold(ViewFrustum.calculate(matrix)) { volume, move -> volume.translated(move[0], move[1], move[2]) }
            val reference = Reference(matrix, moves)
            val scale = if (kind == 4) 8.0 else 0.5
            repeat(12) {
                val min = FloatArray(3) { (reference.move[it].toDouble() + random.nextInt(-6, 7) * scale).toFloat() }
                val max = FloatArray(3) { if (random.nextInt(3) == 0) min[it] else (min[it] + random.nextInt(1, 7) * scale).toFloat() }
                if (random.nextBoolean()) random.touch(reference, min, max)
                test(random, frustum, reference, min, max, moves.size)
            }
        }
    }

    @Test
    fun `boxes match exact arithmetic`() {
        val results = IntArray(3)
        val flat = IntArray(4)
        val translated = IntArray(3)
        var ties = 0
        var near = 0
        var swapped = 0
        random(5) { random, frustum, reference, min, max, moves ->
            for (axis in 0 until 3) {
                // stays flat most of the time
                if (min[axis] != max[axis] || random.nextInt(4) == 0) {
                    min[axis] = random.nudge(min[axis])
                    max[axis] = random.nudge(max[axis])
                }
            }
            if (random.nextBoolean()) {
                for (axis in 0 until 3) if (random.nextBoolean()) min[axis] = max[axis].also { max[axis] = min[axis] }
            }
            val expected = reference.box(min, max)
            val result = frustum.box(min, max)
            if (result != expected) fail("$result, not $expected: ${min.joinToString()} - ${max.joinToString()}, ${reference.planes.contentDeepToString()}")

            results[expected.ordinal]++
            flat[(0 until 3).count { min[it] == max[it] }]++
            translated[moves]++
            if ((0 until 3).any { min[it] > max[it] }) swapped++
            if (reference.tie) ties++
            if (reference.near) near++
        }
        val counts = "${results.joinToString()}; ${flat.joinToString()}; ${translated.joinToString()}; $swapped, $ties, $near"
        assertTrue(results.all { it > 500 }, counts)
        assertTrue(flat.all { it > 300 }, counts)
        assertTrue(translated.all { it > 5000 }, counts)
        assertTrue(swapped > 3000, counts)
        assertTrue(ties > 2000, counts)
        assertTrue(near > 300, counts)
    }

    companion object {
        private const val NOISE = 1.0E-8
        private const val NEAR = 1.0 / (1L shl 40)
        private val NORMALS = arrayOf(
            floatArrayOf(1.0f, 2.0f, 2.0f),
            floatArrayOf(2.0f, 3.0f, 6.0f),
            floatArrayOf(0.0f, 3.0f, 4.0f),
            floatArrayOf(1.0f, 4.0f, 8.0f),
            floatArrayOf(0.0f, 0.0f, 1.0f),
        )
    }
}
