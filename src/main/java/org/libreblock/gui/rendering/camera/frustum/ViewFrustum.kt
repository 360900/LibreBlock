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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The visible volume as six planes with normals that point inwards. All results are those of exact arithmetic,
 * only the test if a box is outside can move bounds in double that are no floats outwards to the next one (see [closeBox]).
 *
 * Tests calculate in double with an error bound (see [ERROR]), one for the whole box first. If a value is smaller than that, each plane gets its own one,
 * and only where that is not enough either, the value is calculated again without rounding.
 *
 * Boxes are tested with twice their center and size (saves halving them), so offsets and radii are doubled too.
 *
 * @param planes [STRIDE] values per plane: unit normal, offset (raised by its largest possible error), twice that error.
 * @param complete all planes are usable; one that is not is stored as unbounded and hides nothing
 * @param matrix the original elements, row by row
 * @param moves all translations, x, y and z of each
 */
class ViewFrustum private constructor(
    private val planes: DoubleArray,
    private val complete: Boolean,
    private val matrix: FloatArray,
    private val moves: FloatArray,
) : Frustum {
    /** See [exactOffset]. */
    @Volatile
    private var exactOffsets: Array<DoubleArray>? = null

    /** Which plane hides a box is not predictable, so all six are calculated and combined before each branch. */
    override fun containsBox(
        minX: Double, minY: Double, minZ: Double,
        maxX: Double, maxY: Double, maxZ: Double,
        originX: Double, originY: Double, originZ: Double,
        full: Boolean,
    ): FrustumResults {
        val x0 = minX - originX
        val y0 = minY - originY
        val z0 = minZ - originZ
        val x1 = maxX - originX
        val y1 = maxY - originY
        val z1 = maxZ - originZ
        val centerX = x1 + x0
        val centerY = y1 + y0
        val centerZ = z1 + z0
        // bounds may be swapped
        val sizeX = abs(x1 - x0)
        val sizeY = abs(y1 - y0)
        val sizeZ = abs(z1 - z0)
        // sums in pairs do not wait for each other
        val error = ((abs(centerX) + abs(centerY)) + (abs(centerZ) + sizeX) + (sizeY + sizeZ)) * ERROR
        // NaN, infinite, or so small or large that a value below could underflow or overflow
        if (!(error > SMALLEST && error < LARGEST)) {
            return closeBox(minX, minY, minZ, maxX, maxY, maxZ, originX, originY, originZ, full)
        }

        val planes = planes
        val reachX = sizeX + error
        val reachY = sizeY + error
        val reachZ = sizeZ + error
        val distance0 = distance(planes, 0, centerX, centerY, centerZ)
        val distance1 = distance(planes, 1, centerX, centerY, centerZ)
        val distance2 = distance(planes, 2, centerX, centerY, centerZ)
        val distance3 = distance(planes, 3, centerX, centerY, centerZ)
        val distance4 = distance(planes, 4, centerX, centerY, centerZ)
        val distance5 = distance(planes, 5, centerX, centerY, centerZ)
        val reach0 = reach(planes, 0, reachX, reachY, reachZ)
        val reach1 = reach(planes, 1, reachX, reachY, reachZ)
        val reach2 = reach(planes, 2, reachX, reachY, reachZ)
        val reach3 = reach(planes, 3, reachX, reachY, reachZ)
        val reach4 = reach(planes, 4, reachX, reachY, reachZ)
        val reach5 = reach(planes, 5, reachX, reachY, reachZ)

        // corners that are farthest inwards, never too small
        val hidden = anyNegative(
            distance0 + reach0,
            distance1 + reach1,
            distance2 + reach2,
            distance3 + reach3,
            distance4 + reach4,
            distance5 + reach5,
        )
        if (hidden) return FrustumResults.OUTSIDE

        val slack = 4.0 * error
        val unsure = anyNegative(
            distance0 + reach0 - (slack + offsetSlack(planes, 0)),
            distance1 + reach1 - (slack + offsetSlack(planes, 1)),
            distance2 + reach2 - (slack + offsetSlack(planes, 2)),
            distance3 + reach3 - (slack + offsetSlack(planes, 3)),
            distance4 + reach4 - (slack + offsetSlack(planes, 4)),
            distance5 + reach5 - (slack + offsetSlack(planes, 5)),
        )
        if (unsure) return closeBox(minX, minY, minZ, maxX, maxY, maxZ, originX, originY, originZ, full)
        if (!full || !complete) return FrustumResults.PARTLY_INSIDE

        // corners that are farthest outwards, never too large
        val outer0 = distance0 - reach0
        val outer1 = distance1 - reach1
        val outer2 = distance2 - reach2
        val outer3 = distance3 - reach3
        val outer4 = distance4 - reach4
        val outer5 = distance5 - reach5
        val unsureInside = anyNegative(
            outer0 - offsetSlack(planes, 0),
            outer1 - offsetSlack(planes, 1),
            outer2 - offsetSlack(planes, 2),
            outer3 - offsetSlack(planes, 3),
            outer4 - offsetSlack(planes, 4),
            outer5 - offsetSlack(planes, 5),
        )
        if (!unsureInside) return FrustumResults.FULLY_INSIDE
        val leaves = anyNegative(
            outer0 + slack,
            outer1 + slack,
            outer2 + slack,
            outer3 + slack,
            outer4 + slack,
            outer5 + slack,
        )
        return if (leaves) FrustumResults.PARTLY_INSIDE else closeBox(minX, minY, minZ, maxX, maxY, maxZ, originX, originY, originZ, true)
    }

    /**
     * For boxes close to a plane, or without an end: every corner has its own error bound for each plane.
     *
     * Bounds that are no floats are rounded outwards, so a box that touches the volume stays visible. Those that are floats stay exact.
     * A box that only leaves the volume by this rounding is still fully inside.
     */
    private fun closeBox(
        minX: Double, minY: Double, minZ: Double,
        maxX: Double, maxY: Double, maxZ: Double,
        originX: Double, originY: Double, originZ: Double,
        full: Boolean,
    ): FrustumResults {
        // bounds may be swapped
        val fromX = min(minX, maxX)
        val fromY = min(minY, maxY)
        val fromZ = min(minZ, maxZ)
        val toX = max(minX, maxX)
        val toY = max(minY, maxY)
        val toZ = max(minZ, maxZ)
        val lowerX = floatBelow(fromX, originX)
        val lowerY = floatBelow(fromY, originY)
        val lowerZ = floatBelow(fromZ, originZ)
        val upperX = floatAbove(toX, originX)
        val upperY = floatAbove(toY, originY)
        val upperZ = floatAbove(toZ, originZ)
        // of both bounds if one of them is
        if (lowerX.isNaN() || lowerY.isNaN() || lowerZ.isNaN()) return FrustumResults.PARTLY_INSIDE

        var inside = full && complete
        for (plane in 0 until PLANES) {
            if (isUnbounded(plane)) continue
            val index = plane * STRIDE
            val towardsX = planes[index] > 0.0
            val towardsY = planes[index + 1] > 0.0
            val towardsZ = planes[index + 2] > 0.0
            val inner = side(plane, if (towardsX) upperX else lowerX, if (towardsY) upperY else lowerY, if (towardsZ) upperZ else lowerZ)
            if (inner < 0.0) return FrustumResults.OUTSIDE
            if (!inside) continue
            val outer = side(plane, if (towardsX) lowerX else upperX, if (towardsY) lowerY else upperY, if (towardsZ) lowerZ else upperZ)
            if (outer >= 0.0) continue
            inside = contains(plane, if (towardsX) fromX else toX, if (towardsY) fromY else toY, if (towardsZ) fromZ else toZ, originX, originY, originZ)
        }
        return if (inside) FrustumResults.FULLY_INSIDE else FrustumResults.PARTLY_INSIDE
    }

    /** The normal is zero, which it is for unusable planes too. */
    private fun isUnbounded(plane: Int) = planes[plane * STRIDE + 3] == Double.POSITIVE_INFINITY

    /** Negative if the point is beyond the plane, zero if it is in it, NaN if infinite coordinates contradict each other. */
    private fun side(plane: Int, x: Float, y: Float, z: Float): Double {
        val index = plane * STRIDE
        val termX = planes[index] * (2.0 * x)
        val termY = planes[index + 1] * (2.0 * y)
        val termZ = planes[index + 2] * (2.0 * z)
        val value = (termX + termY) + (termZ + planes[index + 3])
        val error = (abs(termX) + abs(termY) + abs(termZ)) * ERROR
        // both false for NaN and infinite
        if (value + error < 0.0) return value
        if (value - (error + planes[index + 4]) >= 0.0) return value

        val infinite = infinite(planes[index], x) + infinite(planes[index + 1], y) + infinite(planes[index + 2], z)
        if (infinite != 0.0) return infinite
        val short = shortValue(plane, x, y, z)
        return if (short.isNaN()) exactValue(plane, x, y, z) else short
    }

    /** If the point is not beyond the plane, without rounding its coordinates or the difference to the origin. False if one is infinite or NaN. */
    private fun contains(plane: Int, x: Double, y: Double, z: Double, originX: Double, originY: Double, originZ: Double): Boolean {
        val index = plane * STRIDE
        val termX = planes[index] * (2.0 * (x - originX))
        val termY = planes[index + 1] * (2.0 * (y - originY))
        val termZ = planes[index + 2] * (2.0 * (z - originZ))
        val value = (termX + termY) + (termZ + planes[index + 3])
        if (value + (abs(termX) + abs(termY) + abs(termZ)) * ERROR < 0.0) return false

        val offset = exactOffset(plane)
        val sum = offset.copyOf(offset.size + 3 * 2 * 4)
        var size = offset.size
        for (axis in 0 until 3) {
            if (planes[index + axis] == 0.0) continue
            val position = if (axis == 0) x else if (axis == 1) y else z
            val origin = if (axis == 0) originX else if (axis == 1) originY else originZ
            for (element in doubleArrayOf(element(3, axis), clip(plane, axis))) {
                size = addProduct(sum, size, element, position)
                size = addProduct(sum, size, -element, origin)
            }
        }
        return size == 0 || sum[size - 1] >= 0.0
    }

    private fun infinite(normal: Double, position: Float) = if (normal != 0.0 && position.isInfinite()) normal * position else 0.0

    /**
     * Not normalized, with the exact sign: the parts of the sum are kept without any rounding, see [add].
     * Infinite coordinates are skipped, here they only occur where the normal is zero.
     *
     * An element of a plane can need more bits than a double has, but its two floats multiplied with a coordinate do not.
     */
    private fun exactValue(plane: Int, x: Float, y: Float, z: Float): Double {
        val offset = exactOffset(plane)
        val sum = offset.copyOf(offset.size + 2 * 3)
        var size = offset.size
        for (axis in 0 until 3) {
            val position = (if (axis == 0) x else if (axis == 1) y else z).toDouble()
            if (position.isInfinite()) continue
            size = add(sum, size, element(3, axis) * position)
            size = add(sum, size, clip(plane, axis) * position)
        }
        return if (size == 0) 0.0 else sum[size - 1]
    }

    /** The same if one double holds all steps of the sum, as it mostly does for boxes that touch a plane, else NaN. */
    private fun shortValue(plane: Int, x: Float, y: Float, z: Float): Double {
        val offset = exactOffset(plane)
        if (offset.size > 1) return Double.NaN
        var total = if (offset.isEmpty()) 0.0 else offset[0]
        for (axis in 0 until 3) {
            val position = (if (axis == 0) x else if (axis == 1) y else z).toDouble()
            if (position.isInfinite()) continue
            val first = element(3, axis) * position
            val sum = total + first
            val second = clip(plane, axis) * position
            val next = sum + second
            if (lost(total, first, sum) != 0.0 || lost(sum, second, next) != 0.0) return Double.NaN
            total = next
        }
        return total
    }

    /** The value at the origin with all translations, calculated only once. */
    private fun exactOffset(plane: Int): DoubleArray {
        // two threads may both calculate them, the result is the same
        val offsets = exactOffsets ?: Array(PLANES) { calculateOffset(it) }.also { exactOffsets = it }
        return offsets[plane]
    }

    private fun calculateOffset(plane: Int): DoubleArray {
        val sum = DoubleArray(2 + 2 * moves.size)
        var size = add(sum, 0, element(3, 3))
        size = add(sum, size, clip(plane, 3))
        for (index in moves.indices) {
            size = add(sum, size, -element(3, index % 3) * moves[index])
            size = add(sum, size, -clip(plane, index % 3) * moves[index])
        }
        return sum.copyOf(size)
    }

    private fun element(row: Int, column: Int) = matrix[row * 4 + column].toDouble()

    /** What the plane adds to the element of w. */
    private fun clip(plane: Int, column: Int) = if (plane % 2 == 0) element(plane / 2, column) else -element(plane / 2, column)

    fun translated(x: Float, y: Float, z: Float): ViewFrustum {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return ViewFrustum(unboundedPlanes(), false, matrix, moves)
        val moveX = 2.0 * x
        val moveY = 2.0 * y
        val moveZ = 2.0 * z

        val moved = planes.copyOf()
        for (index in 0 until PLANES * STRIDE step STRIDE) {
            if (moved[index + 3] == Double.POSITIVE_INFINITY) continue
            val shiftX = moved[index] * moveX
            val shiftY = moved[index + 1] * moveY
            val shiftZ = moved[index + 2] * moveZ
            val offset = moved[index + 3] - ((shiftX + shiftY) + shiftZ)
            val error = ((abs(shiftX) + abs(shiftY)) + (abs(shiftZ) + abs(offset))) * ERROR
            moved[index + 3] = offset + error
            moved[index + 4] += 2.0 * error
        }
        val allMoves = moves.copyOf(moves.size + 3)
        allMoves[moves.size] = x
        allMoves[moves.size + 1] = y
        allMoves[moves.size + 2] = z
        return ViewFrustum(moved, complete, matrix, allMoves)
    }

    companion object {
        private const val PLANES = 6
        private const val STRIDE = 5

        /**
         * 16 roundings of u = 2^-53 each. Why that is enough:
         *
         * The tested value is t = sum(n * c) + sum(|n| * s) + d with the unit normal n, center c, size s and offset d; M = sum(|c| + s).
         * Dividing by the rounded length scales the whole plane, which changes no sign. Then n has 2 roundings, c and s 1,
         * the product 1, making the reach 1 and the sums at most 3, together 8. As |n| < 1 + 5u, all terms with n are off by less than 9u * M.
         * Subtracting the origin rounds both bounds of an axis, by up to u * (|c| + s) together, which is in c and in s: 2u * M more.
         * The error e = 16u * M covers that with its own roundings.
         *
         * Sizes are raised by e, so t grows by sum(|n|) * e, which is between e and sqrt(3) * e: t is never too small, and too large by less than 3e.
         * [translated] and [plane] raise d by 16u of all magnitudes in it, they and the sums above need less than 10u of them.
         * So t < 0 is surely outside, and t - 4e - (twice the error of d) >= 0 surely not. The outer corner, with -|n| * s, is the mirrored case.
         *
         * [side] tests a single corner p: t = sum(n * p) + d with 2 roundings in n, 1 in the product and 3 in the sums, so 16u of its own terms are enough.
         *
         * Nothing underflows or overflows: floats are 0 or within 2^-149..2^128, so elements of n and d are 0 or within 2^-279..2^279 before a translation,
         * and products with floats stay far within the range of double. The sign of a sum is never lost, gradual underflow keeps differences exact.
         * Positions in double can be smaller, but if e is above [SMALLEST], what their products lose is far below it.
         * They can be larger too: if e is below [LARGEST], all values stay finite. Otherwise a size could become infinite, times a normal of 0 that is NaN.
         */
        private const val ERROR = 1.0 / (1L shl 49)
        private const val SMALLEST = 1.0E-150
        private const val LARGEST = 1.0E150

        fun calculate(matrix: Mat4f): ViewFrustum {
            // the array of the matrix may be shared with a mutable one
            val elements = FloatArray(4 * 4) { matrix[it / 4, it % 4] }
            val planes = unboundedPlanes()
            var complete = true
            for (row in 0 until 3) {
                if (!plane(planes, row * 2 * STRIDE, elements, row, 1.0)) complete = false
                if (!plane(planes, (row * 2 + 1) * STRIDE, elements, row, -1.0)) complete = false
            }
            return ViewFrustum(planes, complete, elements, FloatArray(0))
        }

        private fun unboundedPlanes(): DoubleArray {
            val planes = DoubleArray(PLANES * STRIDE)
            for (index in 0 until PLANES * STRIDE step STRIDE) planes[index + 3] = Double.POSITIVE_INFINITY
            return planes
        }

        /** Points with w + [sign] * (coordinate [row]) >= 0 in clip space. Returns if the plane is usable, [planes] must be unbounded before. */
        private fun plane(planes: DoubleArray, index: Int, matrix: FloatArray, row: Int, sign: Double): Boolean {
            val x = matrix[3 * 4] + sign * matrix[row * 4]
            val y = matrix[3 * 4 + 1] + sign * matrix[row * 4 + 1]
            val z = matrix[3 * 4 + 2] + sign * matrix[row * 4 + 2]
            val offset = 2.0 * (matrix[3 * 4 + 3] + sign * matrix[row * 4 + 3])

            val length = sqrt(x * x + y * y + z * z)
            // also false for NaN
            if (!(length + abs(offset) < Double.POSITIVE_INFINITY)) return false
            // no direction: all points are visible, or none, then the matrix is broken
            if (length == 0.0) return offset >= 0.0

            val distance = offset / length
            val error = abs(distance) * ERROR
            planes[index] = x / length
            planes[index + 1] = y / length
            planes[index + 2] = z / length
            planes[index + 3] = distance + error
            planes[index + 4] = 2.0 * error
            return true
        }

        /**
         * Adds [value] to the first [size] entries of [sum] and returns how many are used then. Nothing is lost: the rounding error of each addition is kept,
         * the entries stay sorted by magnitude and do not overlap (Shewchuk). None is zero, so the last one has the sign of the sum.
         *
         * Products of two floats are exact in a double, and far from its smallest and largest values.
         */
        private fun add(sum: DoubleArray, size: Int, value: Double): Int {
            var total = value
            var used = 0
            for (index in 0 until size) {
                val part = sum[index]
                val next = total + part
                val lost = lost(total, part, next)
                if (lost != 0.0) sum[used++] = lost
                total = next
            }
            if (total != 0.0) sum[used++] = total
            return used
        }

        /** The same for [a] * [b], which can need two doubles. */
        private fun addProduct(sum: DoubleArray, size: Int, a: Double, b: Double): Int {
            val product = a * b
            return add(sum, add(sum, size, Math.fma(a, b, -product)), product)
        }

        /** The largest float that is not above [position] - [origin]. */
        private fun floatBelow(position: Double, origin: Double): Float {
            val difference = position - origin
            val nearest = difference.toFloat()
            return if (nearest - difference > lost(position, -origin, difference)) Math.nextDown(nearest) else nearest
        }

        /** The smallest float that is not below [position] - [origin]. */
        private fun floatAbove(position: Double, origin: Double): Float {
            val difference = position - origin
            val nearest = difference.toFloat()
            return if (nearest - difference < lost(position, -origin, difference)) Math.nextUp(nearest) else nearest
        }

        /** The exact rounding error of [sum] = [a] + [b] (Knuth). */
        private fun lost(a: Double, b: Double, sum: Double): Double {
            val added = sum - a
            return (a - (sum - added)) + (b - added)
        }

        @Suppress("NOTHING_TO_INLINE")
        private inline fun distance(planes: DoubleArray, plane: Int, x: Double, y: Double, z: Double): Double {
            val index = plane * STRIDE
            return (planes[index] * x + planes[index + 1] * y) + (planes[index + 2] * z + planes[index + 3])
        }

        @Suppress("NOTHING_TO_INLINE")
        private inline fun reach(planes: DoubleArray, plane: Int, x: Double, y: Double, z: Double): Double {
            val index = plane * STRIDE
            return (abs(planes[index]) * x + abs(planes[index + 1]) * y) + abs(planes[index + 2]) * z
        }

        /** Twice the error of the offset. */
        @Suppress("NOTHING_TO_INLINE")
        private inline fun offsetSlack(planes: DoubleArray, plane: Int) = planes[plane * STRIDE + 4]

        /** Combines the sign bits, without a branch. The values must not be NaN (its sign can be set) or -0.0, see [LARGEST]. */
        @Suppress("NOTHING_TO_INLINE")
        private inline fun anyNegative(a: Double, b: Double, c: Double, d: Double, e: Double, f: Double) =
            ((a.toRawBits() or b.toRawBits()) or (c.toRawBits() or d.toRawBits()) or (e.toRawBits() or f.toRawBits())) < 0L
    }
}
