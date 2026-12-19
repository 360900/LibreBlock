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

package org.libreblock.util.math

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions

object DirectionMath {
    private val APPROXIMATE = arrayOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)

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
}
