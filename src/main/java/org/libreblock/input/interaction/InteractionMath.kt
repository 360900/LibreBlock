/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.util.math.SineTable
import kotlin.math.abs
import kotlin.math.floor

/** Directions and vectors of combat/interaction (Terms, Placing blocks). */
object InteractionMath {
    const val RADIANS = 0.017453292f
    private val APPROXIMATE = arrayOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)

    private fun sin(value: Float) = SineTable.sin(value.toDouble())
    private fun cos(value: Float) = SineTable.cos(value.toDouble())

    fun view(pitch: Float, yaw: Float): Vec3d {
        val a = pitch * RADIANS
        val b = -yaw * RADIANS
        val c = cos(a)
        return Vec3d((sin(b) * c).toDouble(), (-sin(a)).toDouble(), (cos(b) * c).toDouble())
    }

    fun approximate(x: Double, y: Double, z: Double): Directions {
        val fx = x.toFloat()
        val fy = y.toFloat()
        val fz = z.toFloat()
        if (fx.isNaN() || fy.isNaN() || fz.isNaN()) return Directions.NORTH
        var best = Directions.DOWN
        var max = Float.NEGATIVE_INFINITY
        for (direction in APPROXIMATE) {
            val dot = fx * direction.x + fy * direction.y + fz * direction.z
            if (dot > max) {
                max = dot
                best = direction
            }
        }
        return best
    }

    fun approximate(vector: Vec3d) = approximate(vector.x, vector.y, vector.z)

    fun horizontal(yaw: Float): Directions = when (Math.floorMod(floor(yaw / 90.0 + 0.5).toInt(), 4)) {
        0 -> Directions.SOUTH
        1 -> Directions.WEST
        2 -> Directions.NORTH
        else -> Directions.EAST
    }

    fun nearestLooking(pitch: Float, yaw: Float): Array<Directions> {
        val a = pitch * RADIANS
        val b = -yaw * RADIANS
        val ps = sin(a)
        val pc = cos(a)
        val ys = sin(b)
        val yc = cos(b)
        val x = if (ys > 0.0f) Directions.EAST else Directions.WEST
        val y = if (ps < 0.0f) Directions.UP else Directions.DOWN
        val z = if (yc > 0.0f) Directions.SOUTH else Directions.NORTH
        val ax = abs(ys)
        val ay = abs(ps)
        val az = abs(yc)
        val mx = ax * pc
        val mz = az * pc
        val order = if (ax > az) {
            when {
                ay > mx -> arrayOf(y, x, z)
                mz > ay -> arrayOf(x, z, y)
                else -> arrayOf(x, y, z)
            }
        } else {
            when {
                ay > mz -> arrayOf(y, z, x)
                mx > ay -> arrayOf(z, x, y)
                else -> arrayOf(z, y, x)
            }
        }
        return arrayOf(order[0], order[1], order[2], order[2].inverted, order[1].inverted, order[0].inverted)
    }

    fun nearestLooking(pitch: Float, yaw: Float, face: Directions?): Array<Directions> {
        val directions = nearestLooking(pitch, yaw)
        if (face == null) return directions
        val first = face.inverted
        return arrayOf(first) + directions.filter { it != first }
    }

    fun nearestVertical(pitch: Float) = if (pitch < 0.0f) Directions.UP else Directions.DOWN
}
