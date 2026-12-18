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


package org.libreblock.gui.rendering.camera.shaking

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.config.profile.profiles.rendering.camera.CameraC
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Damage tilt, view bobbing and screen distortion of spec rendering/camera, rules 27 to 33. */
class CameraShaking(
    private val camera: Camera,
    private val profile: CameraC,
) {
    /** Post-multiplied onto the world projection. */
    var transform: Mat4f? = null
        private set

    /** Post-multiplied onto the hand projection (rule 40, no distortion). */
    var hand: Mat4f = Mat4f()
        private set

    val isEmpty: Boolean get() = transform == null

    fun draw() {
        val session = camera.context.requireSession()
        val entity = session.camera.entity
        val matrix = MMat4f()
        val shaking = shake(matrix, entity, TimeSource.Monotonic.markNow() - entity.lastTickTime, profile.shaking.damageTilt, profile.shaking.walking)
        hand = matrix.unsafe

        val distortion = session.player.distortion
        val world = session.world.environment.partial
        val scale = profile.screenEffects * profile.screenEffects
        transform = distorted(matrix, maxOf(distortion.portal(world), session.player.effectBlend(VisionEffect.Nausea, world)) * scale, distortion.angle(world))?.unsafe ?: if (shaking) hand else null
    }

    companion object {
        private val AXIS = (sqrt(2.0) / 2.0).toFloat()

        /**
         * The damage tilt and, with [walking], the view bobbing of the camera [entity] a frame [elapsed] after its last tick,
         * at partial tick 1 while the tick rate freezes it; returns whether anything was applied.
         */
        fun shake(matrix: MMat4f, entity: Entity, elapsed: Duration, damageTilt: Float, walking: Boolean): Boolean {
            val partial = TickTimer.GAME.since(elapsed, entity.isFrozen)
            var shaking = false
            if (entity is LivingEntity) {
                val death = if (entity.isDeadOrDying) entity.deathTime + partial else null
                shaking = damageTilt(matrix, entity.hurtTime - partial, entity.hurtDuration, entity.hurtDirection, death, damageTilt)
            }
            val physics = entity.physics
            if (walking && entity is PlayerEntity && physics is PlayerPhysics<*>) {
                bob(matrix, physics.walkDistance, physics.walkDistance0, physics.bob, physics.bob0, partial)
                shaking = true
            }
            return shaking
        }

        /** Spec ui/hud statement 13 with rule 28 and entity/combat-visuals 8; returns whether anything was applied. */
        fun damageTilt(matrix: MMat4f, hurt: Float, duration: Int, direction: Float, deathTicks: Float?, strength: Float): Boolean {
            if (deathTicks != null) matrix.rotateZAssign((40.0f - 8000.0f / (minOf(deathTicks, 20.0f) + 200.0f)).rad)
            if (hurt < 0.0f) return deathTicks != null
            val h = hurt / duration
            val s = SineTable.sin((h * h * h * h * PI.toFloat()).toDouble())
            matrix.rotateYAssign((-direction).rad)
            matrix.rotateZAssign((-(s * 14.0 * strength)).toFloat().rad)
            matrix.rotateYAssign(direction.rad)
            return true
        }

        /** Rule 30. */
        fun bob(matrix: MMat4f, walk: Float, walk0: Float, bob: Float, bob0: Float, partial: Float) {
            val g = -(walk + (walk - walk0) * partial)
            val b = bob0 + partial * (bob - bob0)
            val phase = (g * PI.toFloat()).toDouble()
            matrix.translateAssign(SineTable.sin(phase) * b * 0.5f, -abs(SineTable.cos(phase) * b), 0.0f)
            matrix.rotateZAssign((SineTable.sin(phase) * b * 3.0f).rad)
            matrix.rotateXAssign((abs(SineTable.cos((g * PI.toFloat() - 0.2f).toDouble()) * b) * 5.0f).rad)
        }

        /** Rule 33: the x scale divisor k for strength [v]. */
        fun distortionScale(v: Float): Float {
            val k = 5.0f / (v * v + 5.0f) - v * 0.04f
            return k * k
        }

        fun distortion(matrix: MMat4f, v: Float, angle: Float): Boolean {
            if (v <= 0.0f) return false
            val rotation = rotation(angle.rad)
            matrix *= rotation
            matrix.scaleAssign(1.0f / distortionScale(v), 1.0f, 1.0f)
            matrix *= rotation(-angle.rad)
            return true
        }

        /** A copy of [matrix] with the distortion, or null without one; [matrix] stays undistorted for the hand. */
        fun distorted(matrix: MMat4f, v: Float, angle: Float): MMat4f? {
            val world = MMat4f().apply { this *= matrix }
            return if (distortion(world, v, angle)) world else null
        }

        /** Rotation by [angle] radians about the axis (0, √2/2, √2/2). */
        fun rotation(angle: Float): Mat4f {
            val c = kotlin.math.cos(angle)
            val s = kotlin.math.sin(angle)
            val t = 1.0f - c
            val y = AXIS
            val z = AXIS
            val matrix = MMat4f()
            matrix[0, 0] = c
            matrix[0, 1] = -z * s
            matrix[0, 2] = y * s
            matrix[1, 0] = z * s
            matrix[1, 1] = t * y * y + c
            matrix[1, 2] = t * y * z
            matrix[2, 0] = -y * s
            matrix[2, 1] = t * y * z
            matrix[2, 2] = t * z * z + c
            return matrix.unsafe
        }
    }
}
