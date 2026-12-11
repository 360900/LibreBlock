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


package org.libreblock.gui.rendering.camera.view.person

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Camera placement of spec rendering/camera, rules 9, 12 and 17 to 20, with exact trigonometry. */
object CameraPlacement {
    const val BASE_DISTANCE = 4.0f
    const val NEAR = 0.05
    const val MIN_JITTER = 0.1
    const val SLEEP_LIFT = 0.15

    fun lerp(t: Double, a: Double, b: Double) = a + t * (b - a)

    fun eye(previous: Vec3d, position: Vec3d, eyeHeight: Double, partial: Double) = Vec3d(
        lerp(partial, previous.x, position.x),
        lerp(partial, previous.y, position.y) + eyeHeight,
        lerp(partial, previous.z, position.z),
    )

    fun forward(rotation: EntityRotation): Vec3d {
        val yaw = Math.toRadians(rotation.yaw.toDouble())
        val pitch = Math.toRadians(rotation.pitch.toDouble())
        return Vec3d(-sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch))
    }

    fun up(rotation: EntityRotation): Vec3d {
        val yaw = Math.toRadians(rotation.yaw.toDouble())
        val pitch = Math.toRadians(rotation.pitch.toDouble())
        return Vec3d(-sin(yaw) * sin(pitch), cos(pitch), cos(yaw) * sin(pitch))
    }

    fun left(rotation: EntityRotation): Vec3d {
        val yaw = Math.toRadians(rotation.yaw.toDouble())
        return Vec3d(cos(yaw), 0.0, sin(yaw))
    }

    /** Rule 17: third person front looks back at the entity. */
    fun front(rotation: EntityRotation) = EntityRotation(rotation.yaw + 180.0f, -rotation.pitch)

    /** Rule 18. */
    fun distance(scale: Float, distance: Float, vehicleScale: Float?, vehicleDistance: Float?): Float {
        val own = scale * distance
        if (vehicleScale == null || vehicleDistance == null) return own
        return max(own, vehicleScale * vehicleDistance)
    }

    /** Rule 19: [fov] in degrees, the larger of the current and the option value. */
    fun jitter(rotation: EntityRotation, fov: Double, aspect: Double) = max(MIN_JITTER, jitterLength(rotation, fov, aspect))

    fun jitterLength(rotation: EntityRotation, fov: Double, aspect: Double): Double {
        val h = tan(Math.toRadians(fov) / 2.0) * NEAR
        val w = h * aspect
        val forward = forward(rotation)
        val up = up(rotation)
        val left = left(rotation)
        val x = forward.x * NEAR + up.x * h + left.x * w
        val y = forward.y * NEAR + up.y * h + left.y * w
        val z = forward.z * NEAR + up.z * h + left.z * w
        return sqrt(x * x + y * y + z * z)
    }

    /**
     * Rule 19: shortens [distance] by casting 8 rays backwards from the jittered corners around [position].
     * [raycast] returns the distance to the first block visual shape hit along a unit direction, or null.
     */
    fun collide(position: Vec3d, rotation: EntityRotation, distance: Float, fov: Double, aspect: Double, raycast: (Vec3d, Vec3d) -> Double?): Float {
        val forward = forward(rotation)
        val direction = Vec3d(-forward.x, -forward.y, -forward.z)
        val jitter = jitter(rotation, fov, aspect)
        var d = distance
        for (i in 0 until 8) {
            val start = Vec3d(
                position.x + jitter * (if (i and 1 != 0) 1 else -1),
                position.y + jitter * (if (i and 2 != 0) 1 else -1),
                position.z + jitter * (if (i and 4 != 0) 1 else -1),
            )
            val hit = raycast(start, direction) ?: continue
            if (hit > d) continue
            val squared = (hit * hit).toFloat()
            if (squared < d * d) d = sqrt(squared)
        }
        return d
    }

    fun detach(position: Vec3d, rotation: EntityRotation, distance: Float): Vec3d {
        val forward = forward(rotation)
        return Vec3d(position.x - forward.x * distance, position.y - forward.y * distance, position.z - forward.z * distance)
    }

    /** Rule 20: [bedYaw] is the bed's facing as yaw (south 0, west 90, north 180, east 270), null without bed. */
    fun sleeping(bedYaw: Float?) = if (bedYaw == null) EntityRotation(0.0f, 0.0f) else EntityRotation(bedYaw - 180.0f, 0.0f)

    fun sleeping(position: Vec3d) = Vec3d(position.x, position.y + SLEEP_LIFT, position.z)
}
