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
import de.bixilon.kutil.math.Trigonometry.cos
import de.bixilon.kutil.math.Trigonometry.sin
import de.bixilon.kutil.math.interpolation.FloatInterpolation.interpolateLinear
import de.bixilon.kutil.math.simple.FloatMath.clamp
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.config.profile.profiles.rendering.camera.shaking.ShakingC
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.tick.TickUtil
import kotlin.math.PI
import kotlin.math.abs
import kotlin.time.TimeSource

/** Vanilla view bobbing and hurt tilt */
class CameraShaking(
    private val camera: Camera,
    private val profile: ShakingC,
) {
    var transform: Mat4f? = null
        private set
    val isEmpty: Boolean get() = transform == null

    fun draw() {
        val entity = camera.context.requireSession().camera.entity
        if (!profile.enabled) {
            transform = null
            return
        }
        val delta = ((TimeSource.Monotonic.markNow() - entity.lastTickTime) / TickUtil.TIME_PER_TICK).toFloat().clamp(0.0f, 1.0f)
        val matrix = MMat4f()
        var shaking = false
        if (profile.damage && entity is LivingEntity) shaking = matrix.hurt(entity, delta)
        val physics = entity.physics
        if (profile.walking && physics is PlayerPhysics<*>) shaking = matrix.bob(physics, delta) || shaking
        transform = if (shaking) matrix.unsafe else null
    }

    private fun MMat4f.hurt(entity: LivingEntity, delta: Float): Boolean {
        var shaking = false
        if (entity.health <= 0.0) {
            rotateZAssign((40.0f - 8000.0f / (minOf(entity.deathTime + delta, 20.0f) + 200.0f)).rad)
            shaking = true
        }
        var progress = entity.hurtTime - delta
        if (progress < 0.0f) return shaking
        progress /= LivingEntity.HURT_DURATION
        val tilt = sin(progress * progress * progress * progress * PI.toFloat()) * 14.0f * profile.amplifier
        rotateYAssign(-entity.hurtDirection.rad)
        rotateZAssign(-tilt.rad)
        rotateYAssign(entity.hurtDirection.rad)
        return true
    }

    private fun MMat4f.bob(physics: PlayerPhysics<*>, delta: Float): Boolean {
        val bob = interpolateLinear(delta, physics.bob0, physics.bob) * profile.amplifier
        if (bob == 0.0f) return false
        val walked = -(physics.walkDistance + (physics.walkDistance - physics.walkDistance0) * delta) * PI.toFloat()
        translateAssign(sin(walked) * bob * 0.5f, -abs(cos(walked) * bob), 0.0f)
        rotateZAssign((sin(walked) * bob * 3.0f).rad)
        rotateXAssign((abs(cos(walked - 0.2f) * bob) * 5.0f).rad)
        return true
    }
}
