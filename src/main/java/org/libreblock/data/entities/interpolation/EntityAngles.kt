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

package org.libreblock.data.entities.interpolation

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.physics.VanillaMath
import org.libreblock.util.math.SineTable

/** Angle arithmetic of entity/client-entities, Notation. */
object EntityAngles {

    fun wrap(angle: Float): Float {
        var value = angle % 360.0f
        if (value >= 180.0f) value -= 360.0f
        if (value < -180.0f) value += 360.0f
        return value
    }

    fun wrap(angle: Double): Double {
        var value = angle % 360.0
        if (value >= 180.0) value -= 360.0
        if (value < -180.0) value += 360.0
        return value
    }

    fun lerpAngle(delta: Float, from: Float, to: Float) = from + delta * wrap(to - from)

    fun lerpAngle(delta: Double, from: Double, to: Double) = from + delta * wrap(to - from)

    fun lerp(delta: Float, from: Float, to: Float) = from + delta * (to - from)

    fun lerp(delta: Double, from: Double, to: Double) = from + delta * (to - from)

    fun lerp(delta: Double, from: Vec3d, to: Vec3d) = Vec3d(lerp(delta, from.x, to.x), lerp(delta, from.y, to.y), lerp(delta, from.z, to.z))

    /** Clamp-towards: [target] moved back towards [base] so they differ by at most [max]. */
    fun clampTowards(base: Float, target: Float, max: Float) = target - wrap(target - base).coerceIn(-max, max)

    /** Shifts [old] by ±360 until [current] − old lies in [−180, 180). */
    fun rebase(current: Float, old: Float): Float {
        var value = old
        while (current - value < -180.0f) value -= 360.0f
        while (current - value >= 180.0f) value += 360.0f
        return value
    }

    private fun rad(degrees: Float) = degrees * (Math.PI.toFloat() / 180.0f)

    fun rotateX(vector: Vec3d, degrees: Float): Vec3d {
        val angle = rad(degrees)
        return rotateX(vector, VanillaMath.cos(angle).toDouble(), VanillaMath.sin(angle).toDouble())
    }

    private fun rotateX(vector: Vec3d, cos: Double, sin: Double) =
        Vec3d(vector.x, vector.y * cos + vector.z * sin, vector.z * cos - vector.y * sin)

    fun rotateY(vector: Vec3d, degrees: Float): Vec3d {
        val angle = rad(degrees)
        return rotateY(vector, VanillaMath.cos(angle).toDouble(), VanillaMath.sin(angle).toDouble())
    }

    private fun rotateY(vector: Vec3d, cos: Double, sin: Double) =
        Vec3d(vector.x * cos + vector.z * sin, vector.y, vector.z * cos - vector.x * sin)

    fun rotateZ(vector: Vec3d, degrees: Float): Vec3d {
        val cos = VanillaMath.cos(rad(degrees)).toDouble()
        val sin = VanillaMath.sin(rad(degrees)).toDouble()
        return Vec3d(vector.x * cos + vector.y * sin, vector.y * cos - vector.x * sin, vector.z)
    }

    fun rotateItemParticle(vector: Vec3d, pitch: Float, yaw: Float): Vec3d {
        val pitchRadians = rad(-pitch).toDouble()
        val yawRadians = rad(-yaw).toDouble()
        val pitched = rotateX(vector, SineTable.cos(pitchRadians).toDouble(), SineTable.sin(pitchRadians).toDouble())
        return rotateY(pitched, SineTable.cos(yawRadians).toDouble(), SineTable.sin(yawRadians).toDouble())
    }
}
