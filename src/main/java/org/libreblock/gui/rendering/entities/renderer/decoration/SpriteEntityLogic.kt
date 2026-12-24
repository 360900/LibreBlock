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


package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.Lcg48
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/** Behaviors 84 and 85: geometry and colours of the experience orb, painting and lightning bolt. */
object SpriteEntityLogic {

    object ExperienceOrb {
        const val LIFT = 0.1f
        const val SCALE = 0.3f
        const val SHADOW = 0.15f
        const val SHADOW_STRENGTH = 0.75f
        const val ALPHA = 128
        private val THRESHOLDS = intArrayOf(3, 7, 17, 37, 73, 149, 307, 617, 1237, 2477)

        /** The icon of an orb value: the number of inclusive thresholds reached. */
        fun icon(value: Int) = THRESHOLDS.count { value >= it }

        /** U and V start of an icon in the 4 by 4 grid (each icon spans 16/64). */
        fun uv(icon: Int) = Pair((icon % 4) * 16 / 64.0f, (icon / 4) * 16 / 64.0f)

        /** Red, green and blue at [age] ticks: red (sin(age/2) + 1) × 0.5 × 255, blue (sin(age/2 + 4π/3) + 1) × 0.1 × 255, truncated. */
        fun colour(age: Float): Triple<Int, Int, Int> {
            val red = ((sin(age / 2.0f) + 1.0f) * 0.5f * 255.0f).toInt()
            val blue = ((sin(age / 2.0f + (4.0 * PI / 3.0).toFloat()) + 1.0f) * 0.1f * 255.0f).toInt()
            return Triple(red, 255, blue)
        }

        /** The block light: normal block light plus 7, clamped to 0 through 15. */
        fun blockLight(light: Int) = (light + 7).coerceIn(0, 15)
    }

    object Painting {
        const val FRONT_Z = -0.03125f
        const val BACK_Z = 0.03125f

        /** Horizontal direction index: south 0, west 1, north 2, east 3. */
        fun index(direction: Directions) = when (direction) {
            Directions.SOUTH -> 0
            Directions.WEST -> 1
            Directions.NORTH -> 2
            Directions.EAST -> 3
            else -> 0
        }

        /** The Y turn: 180 minus 90 times the horizontal direction index, degrees. */
        fun yaw(direction: Directions) = 180.0f - 90.0f * index(direction)

        /** One cell: X and Y span in blocks after the turn, and the front sprite U and V fractions at its low and high edges. */
        data class Cell(val x0: Float, val x1: Float, val y0: Float, val y1: Float, val u0: Float, val u1: Float, val v0: Float, val v1: Float)

        fun cell(i: Int, j: Int, width: Int, height: Int) = Cell(
            i - width / 2.0f, i + 1 - width / 2.0f, j - height / 2.0f, j + 1 - height / 2.0f,
            (width - i).toFloat() / width, (width - i - 1).toFloat() / width, (height - j).toFloat() / height, (height - j - 1).toFloat() / height,
        )

        /** The block position whose light cell (i, j) uses. */
        fun light(position: Vec3d, direction: Directions, i: Int, j: Int, width: Int, height: Int): BlockPosition {
            val u = i - width / 2.0 + 0.5
            val v = j - height / 2.0 + 0.5
            var x = floor(position.x).toInt()
            var z = floor(position.z).toInt()
            when (direction) {
                Directions.NORTH -> x = floor(position.x + u).toInt()
                Directions.SOUTH -> x = floor(position.x - u).toInt()
                Directions.WEST -> z = floor(position.z - u).toInt()
                Directions.EAST -> z = floor(position.z + u).toInt()
                else -> Unit
            }
            return BlockPosition(x.clampX(), floor(position.y + v).toInt().clampY(), z.clampZ())
        }
    }

    object Lightning {
        const val SEGMENTS = 8
        const val LAYERS = 4
        const val BRANCHES = 3
        val COLOUR = floatArrayOf(0.45f, 0.45f, 0.5f, 0.3f)

        /** One bolt segment: its upper and lower X, Z points (blocks) and radii. */
        data class Segment(val layer: Int, val branch: Int, val index: Int, val upperX: Float, val upperZ: Float, val lowerX: Float, val lowerZ: Float, val upperRadius: Float, val lowerRadius: Float)

        /** The trunk segment offsets (X then Z per segment 0 to 7) and the final offset, from a generator seeded with [seed]. */
        fun offsets(seed: Long): Pair<Array<FloatArray>, FloatArray> {
            val random = Lcg48(seed)
            val offsets = Array(SEGMENTS) { FloatArray(2) }
            var x = 0.0f
            var z = 0.0f
            for (s in SEGMENTS - 1 downTo 0) {
                offsets[s][0] = x; offsets[s][1] = z
                x += random.nextInt(11) - 5
                z += random.nextInt(11) - 5
            }
            return offsets to floatArrayOf(x, z)
        }

        fun segments(seed: Long): List<Segment> {
            val (offsets, final) = offsets(seed)
            val segments = ArrayList<Segment>()
            for (layer in 0 until LAYERS) {
                val random = Lcg48(seed)
                val radius = 0.1f + 0.2f * layer
                for (branch in 0 until BRANCHES) {
                    val start = SEGMENTS - 1 - branch
                    val end = if (branch == 0) 0 else start - 2
                    var x = offsets[start][0] - final[0]
                    var z = offsets[start][1] - final[1]
                    for (s in start downTo end) {
                        val upperX = x
                        val upperZ = z
                        if (branch == 0) {
                            x += random.nextInt(11) - 5; z += random.nextInt(11) - 5
                        } else {
                            x += random.nextInt(31) - 15; z += random.nextInt(31) - 15
                        }
                        val upper = if (branch == 0) radius * (0.1f * s + 1.0f) else radius
                        val lower = if (branch == 0) radius * (0.1f * (s - 1) + 1.0f) else radius
                        segments += Segment(layer, branch, s, upperX, upperZ, x, z, upper, lower)
                    }
                }
            }
            return segments
        }

        /** Every quad of the bolt shaped by [seed]. */
        fun quads(seed: Long) = segments(seed).flatMap { quads(it) }

        private val CORNERS = arrayOf(intArrayOf(-1, -1, 1, -1), intArrayOf(1, -1, 1, 1), intArrayOf(1, 1, -1, 1), intArrayOf(-1, 1, -1, -1))

        /** The four quads of a segment, each lower first corner, upper first corner, upper second corner, lower second corner. */
        fun quads(segment: Segment): List<List<Vec3f>> = with(segment) {
            val lowerY = 16.0f * index
            val upperY = 16.0f * (index + 1)
            CORNERS.map { (x0, z0, x1, z1) ->
                listOf(
                    Vec3f(lowerX + x0 * lowerRadius, lowerY, lowerZ + z0 * lowerRadius),
                    Vec3f(upperX + x0 * upperRadius, upperY, upperZ + z0 * upperRadius),
                    Vec3f(upperX + x1 * upperRadius, upperY, upperZ + z1 * upperRadius),
                    Vec3f(lowerX + x1 * lowerRadius, lowerY, lowerZ + z1 * lowerRadius),
                )
            }
        }
    }
}
