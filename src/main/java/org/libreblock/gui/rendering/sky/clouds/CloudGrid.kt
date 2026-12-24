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

package org.libreblock.gui.rendering.sky.clouds

import org.libreblock.config.profile.profiles.rendering.sky.cloud.CloudC
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Cloud cells, scrolling, visit order and faces (rendering/sky, rules 21 to 27). */
object CloudGrid {
    const val CELL = 12
    const val THICKNESS = 4.0f
    const val EMPTY_ALPHA = 10
    const val SPEED = 0.030000001

    /** Cells between the patterns of two layers */
    private const val LAYER_SHIFT = 16

    enum class Face(val brightness: Float, val corners: Array<FloatArray>) {
        BOTTOM(0.7f, arrayOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(1f, 0f, 1f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 0f, 0f))),
        TOP(1.0f, arrayOf(floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, 1f, 1f), floatArrayOf(1f, 1f, 1f), floatArrayOf(1f, 1f, 0f))),
        NORTH(0.8f, arrayOf(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 1f, 0f), floatArrayOf(1f, 1f, 0f), floatArrayOf(1f, 0f, 0f))),
        SOUTH(0.8f, arrayOf(floatArrayOf(1f, 0f, 1f), floatArrayOf(1f, 1f, 1f), floatArrayOf(0f, 1f, 1f), floatArrayOf(0f, 0f, 1f))),
        WEST(0.9f, arrayOf(floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 1f, 1f), floatArrayOf(0f, 1f, 0f), floatArrayOf(0f, 0f, 0f))),
        EAST(0.9f, arrayOf(floatArrayOf(1f, 0f, 0f), floatArrayOf(1f, 1f, 0f), floatArrayOf(1f, 1f, 1f), floatArrayOf(1f, 0f, 1f))),
        ;
    }

    enum class Relation { ABOVE, INSIDE, BELOW }

    /** A non-empty cell and which of its north, east, south and west neighbours are empty. */
    class Cell(val north: Boolean, val east: Boolean, val south: Boolean, val west: Boolean)

    class CloudTexture(val width: Int, val height: Int, alpha: (x: Int, z: Int) -> Int) {
        private val filled = BooleanArray(width * height) { alpha(it % width, it / width) >= EMPTY_ALPHA }
        private val cells = Array(width * height) { index ->
            if (!filled[index]) return@Array null
            val x = index % width
            val z = index / width
            Cell(empty(x, z - 1), empty(x + 1, z), empty(x, z + 1), empty(x - 1, z))
        }

        private fun empty(x: Int, z: Int) = !filled[Math.floorMod(x, height) % width + Math.floorMod(z, height) % height * width]

        operator fun get(x: Int, z: Int): Cell? = cells[Math.floorMod(x, width) + Math.floorMod(z, height) * width]
    }

    /** The sampled cloud origin's cell and in-cell offsets after removing whole texture periods (rule 23). */
    class Origin(val cellX: Int, val cellZ: Int, val offsetX: Float, val offsetZ: Float)

    fun origin(cameraX: Double, cameraZ: Double, gameTime: Long, partial: Float, width: Int, height: Int): Origin {
        val o = Math.floorMod(gameTime, 400L * width).toDouble() + partial
        var x = cameraX + o * SPEED
        var z = cameraZ + 3.96
        val periodX = CELL.toDouble() * width
        val periodZ = CELL.toDouble() * height
        x -= floor(x / periodX) * periodX
        z -= floor(z / periodZ) * periodZ
        val cellX = floor(x / CELL).toInt()
        val cellZ = floor(z / CELL).toInt()
        return Origin(cellX, cellZ, (x - cellX * CELL).toFloat(), (z - cellZ * CELL).toFloat())
    }

    /** [origin] of one of LibreBlock's extra cloud layers; layer 0 is the plain one. Higher layers are shifted and move faster, so the patterns differ. */
    fun origin(layer: Int, cameraX: Double, cameraZ: Double, gameTime: Long, partial: Float, width: Int, height: Int): Origin {
        val shift = layer * LAYER_SHIFT * CELL.toDouble()
        return origin(cameraX + shift, cameraZ + shift, gameTime * (layer + 1), partial * (layer + 1), width, height)
    }

    /** The bottom of [layer] for clouds at [height], at most [maxDistance] blocks above the camera. */
    fun bottom(layer: Int, height: Float, cameraY: Double, maxDistance: Float): Float {
        val bottom = if (maxDistance >= CloudC.UNLIMITED_DISTANCE) height else minOf(height, (cameraY + maxDistance).toFloat())
        return bottom + layer * THICKNESS
    }

    fun radius(rangeChunks: Int) = ceil(rangeChunks * 16 / CELL.toFloat()).toInt()

    fun relation(cloudBottom: Float, cameraY: Double): Relation {
        val bottom = (cloudBottom - cameraY).toFloat()
        val top = bottom + THICKNESS
        return when {
            top < 0.0f -> Relation.ABOVE
            bottom > 0.0f -> Relation.BELOW
            else -> Relation.INSIDE
        }
    }

    @Volatile
    private var cachedOffsets = IntArray(0) to -1

    /** Relative cells in rings of increasing |x| + |z|, (x, -z) before (x, z) (rule 25a). */
    fun cells(radius: Int): List<Pair<Int, Int>> {
        val offsets = offsets(radius)
        return List(offsets.size / 2) { offsets[it * 2] to offsets[it * 2 + 1] }
    }

    /** [cells] as x and z pairs in one array, cached for the last radius; callers must not modify it. */
    fun offsets(radius: Int): IntArray {
        cachedOffsets.let { if (it.second == radius) return it.first }
        val result = ArrayList<Int>()
        val square = radius * radius
        for (ring in 0..2 * radius) {
            for (x in -ring..ring) {
                val z = ring - abs(x)
                if (z > radius || x * x + z * z > square) continue
                if (z == 0) {
                    result += x; result += 0
                } else {
                    result += x; result += -z
                    result += x; result += z
                }
            }
        }
        return result.toIntArray().also { cachedOffsets = it to radius }
    }

    /** Faces a fancy cell emits, then its interior faces (rules 25 and 25a). */
    fun faces(cell: Cell, x: Int, z: Int, relation: Relation): Pair<List<Face>, List<Face>> {
        val faces = ArrayList<Face>(6)
        val interior = ArrayList<Face>(6)
        faces(cell, x, z, relation) { face, inside -> if (inside) interior += face else faces += face }
        return faces to interior
    }

    /** [faces] without allocating: [emit] gets each face and whether it is an interior one, in the same order. */
    inline fun faces(cell: Cell, x: Int, z: Int, relation: Relation, emit: (Face, Boolean) -> Unit) {
        if (relation != Relation.BELOW) emit(Face.TOP, false)
        if (relation != Relation.ABOVE) emit(Face.BOTTOM, false)
        if (cell.north && z > 0) emit(Face.NORTH, false)
        if (cell.south && z < 0) emit(Face.SOUTH, false)
        if (cell.west && x > 0) emit(Face.WEST, false)
        if (cell.east && x < 0) emit(Face.EAST, false)
        if (abs(x) <= 1 && abs(z) <= 1) for (face in INTERIOR) emit(face, true)
    }

    @PublishedApi internal val INTERIOR = arrayOf(Face.BOTTOM, Face.TOP, Face.NORTH, Face.SOUTH, Face.WEST, Face.EAST)

    /** Cloud alpha after the linear fog on the interpolated spherical distance (rule 27). */
    fun fogAlpha(alpha: Float, distance: Float, end: Float) = alpha * (1.0f - if (end <= 0.0f) 1.0f else (distance / end).coerceIn(0.0f, 1.0f))
}
