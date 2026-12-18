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
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Camera placement of spec rendering/camera, rules 8 to 10, 12 and 17 to 20, with exact trigonometry. */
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

    /** Rule 8: a camera entity frozen by the tick rate is placed at partial tick 1. */
    fun partial(frozen: Boolean, partial: Float) = if (frozen) 1.0f else partial

    /** The head yaw of another living camera entity, by the shortest wrapped angle and the current value at partial tick 1. */
    fun headYaw(partial: Float, previous: Float, current: Float) = if (partial == 1.0f) current else EntityRenderLogic.rotLerpDegrees(partial, previous, current)

    /** The local player's yaw by the shortest wrapped angle and its pitch linearly, the current values at partial tick 1. */
    fun rotation(partial: Float, previous: EntityRotation, current: EntityRotation) =
        if (partial == 1.0f) current else EntityRotation(EntityRenderLogic.rotLerpDegrees(partial, previous.yaw, current.yaw), previous.pitch + partial * (current.pitch - previous.pitch))

    /** Rule 10: the eye of a rider of a minecart with a pending track step, from the cart's interpolated position [cart]. */
    fun minecart(cart: Vec3d, riding: Vec3d, cartPosition: Vec3d, attachment: Vec3d, eyeHeight: Double) = Vec3d(
        cart.x + (riding.x - cartPosition.x - attachment.x),
        cart.y + (riding.y - cartPosition.y - attachment.y) + eyeHeight,
        cart.z + (riding.z - cartPosition.z - attachment.z),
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
