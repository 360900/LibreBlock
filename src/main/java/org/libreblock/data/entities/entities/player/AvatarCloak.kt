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

package org.libreblock.data.entities.entities.player

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.FloatMath.clamp
import org.libreblock.util.math.SineTable
import kotlin.math.PI

/** The lagging cape anchor of an avatar: a per-tick spring toward the avatar position that snaps on teleports. */
class AvatarCloak {
    var position = Vec3d.EMPTY
        private set
    var position0 = Vec3d.EMPTY
        private set
    var fallFlyingTicks = 0
        private set

    fun tick(target: Vec3d, fallFlying: Boolean = false) {
        fallFlyingTicks = if (fallFlying) fallFlyingTicks + 1 else 0
        val previous = position
        val x = axis(previous.x, target.x)
        val y = axis(previous.y, target.y)
        val z = axis(previous.z, target.z)
        position0 = Vec3d(if (x.second) target.x else previous.x, if (y.second) target.y else previous.y, if (z.second) target.z else previous.z)
        position = Vec3d(x.first, y.first, z.first)
    }

    private fun axis(cloak: Double, target: Double): Pair<Double, Boolean> {
        val delta = target - cloak
        if (delta > SNAP || delta < -SNAP) return Pair(target, true)
        return Pair(cloak + delta * SPRING, false)
    }

    /** Interpolated cloak position minus the interpolated avatar position. */
    fun offset(progress: Float, entity0: Vec3d, entity1: Vec3d): Vec3d {
        val t = progress.toDouble()
        return Vec3d(
            lerp(t, position0.x, position.x) - lerp(t, entity0.x, entity1.x),
            lerp(t, position0.y, position.y) - lerp(t, entity0.y, entity1.y),
            lerp(t, position0.z, position.z) - lerp(t, entity0.z, entity1.z),
        )
    }

    private fun lerp(t: Double, a: Double, b: Double) = a + t * (b - a)

    /** Cape angles in degrees: [flap] (pitch term), [lean] (backwards) and [lean2] (sideways). */
    data class Angles(val flap: Float, val lean: Float, val lean2: Float) {
        val pitch get() = 6.0f + lean / 2.0f + flap
        val roll get() = lean2 / 2.0f
        val yaw get() = 180.0f - lean2 / 2.0f
    }

    companion object {
        const val SNAP = 10.0
        const val SPRING = 0.25

        /** [offset] is the interpolated cloak offset, [yaw] the interpolated body yaw, [walk] and [bob] already interpolated. */
        fun angles(offset: Vec3d, yaw: Float, fallFlyingTicks: Int, progress: Float, walk: Float, bob: Float): Angles {
            val radians = yaw * (PI.toFloat() / 180.0f)
            val fx = SineTable.sin(radians.toDouble()).toDouble()
            val fz = (-SineTable.cos(radians.toDouble())).toDouble()
            val flight = fallFlyingTicks.toFloat() + progress
            val scale = (flight * flight / 100.0f).clamp(0.0f, 1.0f)
            val flap = (offset.y.toFloat() * 10.0f).clamp(-6.0f, 32.0f)
            val lean = ((offset.x * fx + offset.z * fz).toFloat() * 100.0f * (1.0f - scale)).clamp(0.0f, 150.0f)
            val lean2 = ((offset.x * fz - offset.z * fx).toFloat() * 100.0f).clamp(-20.0f, 20.0f)
            return Angles(flap + SineTable.sin((walk * 6.0f).toDouble()) * 32.0f * bob, lean, lean2)
        }
    }
}
