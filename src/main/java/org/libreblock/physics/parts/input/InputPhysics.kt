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

package org.libreblock.physics.parts.input

import org.libreblock.data.registries.blocks.base.BlockBase
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.PhysicsConstants
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.climbing.ClimbingPhysics.applyClimbingSpeed
import org.libreblock.physics.parts.climbing.ClimbingPhysics.limitClimbingSpeed

object InputPhysics {
    const val FRICTION_WEIGHT = 0.21600002f
    const val FRICTION_MULTIPLIER = 0.91f

    fun LivingEntityPhysics<*>.applyMovementInput(input: MovementInput, speed: Float) {
        this.velocity += input.getVelocity(speed, rotation.yaw)
    }


    fun LivingEntityPhysics<*>.getBlockFriction(): Float {
        val friction = getOnState(EntityPhysics.FRICTION_OFFSET)?.block?.friction ?: BlockBase.DEFAULT_FRICTION
        val modifier = entity.attributes[MinecraftAttributes.FRICTION_MODIFIER].toFloat()
        return (1.0f - (1.0f - friction) * modifier).coerceIn(0.0f, 1.0f)
    }

    fun LivingEntityPhysics<*>.getGroundSpeed(friction: Float): Float {
        if (friction > 0.6) return movementSpeed * (FRICTION_WEIGHT / (friction * friction * friction))
        return movementSpeed
    }

    private fun LivingEntityPhysics<*>.applyGravity(velocity: Double, gravity: Double): Double {
        val levitation = entity.effects[MovementEffect.Levitation]
        if (levitation != null) return velocity + (0.05 * (levitation.amplifier + 1) - velocity) * 0.2
        if (entity.session.world.chunks[getOnPosition(EntityPhysics.FRICTION_OFFSET).chunkPosition] != null) return velocity - gravity
        return if (position.y > BlockPosition.MIN_Y) -0.1 else 0.0
    }

    fun LivingEntityPhysics<*>.travelNormal(input: MovementInput) {
        val friction = if (onGround) getBlockFriction() else 1.0f
        val horizontal = friction * getDrag(FRICTION_MULTIPLIER)
        applyMovementInput(input, if (onGround) getGroundSpeed(friction) else airSpeed)

        limitClimbingSpeed()
        move()
        val gravity = getEffectiveGravity(velocity.y)
        applyClimbingSpeed()

        this.velocity.x *= horizontal
        this.velocity.y = applyGravity(velocity.y, gravity) * getDrag(PhysicsConstants.AIR_RESISTANCEf)
        this.velocity.z *= horizontal
    }
}
