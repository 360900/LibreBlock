/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.physics.input

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.physics.PhysicsConstants
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.VanillaMath.yawRad
import kotlin.math.sqrt

data class MovementInput(
    var forwards: Float = 0.0f,
    var upwards: Float = 0.0f,
    var sideways: Float = 0.0f,

    var jumping: Boolean = false,
) {

    fun reset() {
        forwards = 0.0f
        upwards = 0.0f
        sideways = 0.0f

        jumping = false
    }

    fun applyAirResistance() {
        forwards *= PhysicsConstants.AIR_RESISTANCEf
        sideways *= PhysicsConstants.AIR_RESISTANCEf
    }

    fun getVelocity(speed: Float, yaw: Float): Vec3d {
        var x = sideways.toDouble()
        var z = forwards.toDouble()
        val length2 = x * x + z * z
        if (length2 < 1.0E-7) return Vec3d.EMPTY
        if (length2 > 1.0) {
            val length = sqrt(length2)
            x /= length
            z /= length
        }
        x *= speed
        z *= speed
        val sin = VanillaMath.sin(yaw.yawRad)
        val cos = VanillaMath.cos(yaw.yawRad)

        return Vec3d(x * cos - z * sin, 0.0, z * cos + x * sin)
    }
}
