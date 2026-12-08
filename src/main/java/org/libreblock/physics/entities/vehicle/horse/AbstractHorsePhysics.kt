/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.physics.entities.vehicle.horse

import de.bixilon.kutil.math.Trigonometry
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.JumpPhysics
import org.libreblock.physics.parts.JumpPhysics.getJumpBoost
import org.libreblock.physics.parts.JumpPhysics.getJumpVelocityMultiplier
import org.libreblock.physics.parts.climbing.ClimbablePhysics

abstract class AbstractHorsePhysics<E : AbstractHorse>(entity: E) : LivingEntityPhysics<E>(entity), ClimbablePhysics {
    override fun canClimb() = false
    override val stepHeight get() = if (entity.primaryPassenger is PlayerEntity) maxOf(super.stepHeight, 1.0f) else super.stepHeight
    private var jumpPending = 0.0f

    fun onPlayerJump(strength: Int) {
        if (!entity.isSaddled) return
        jumpPending = if (strength >= 90) 1.0f else 0.4f + 0.4f * strength / 90.0f
    }

    private fun jump(scale: Float, forwards: Float) {
        velocity.y = entity.attributes[MinecraftAttributes.HORSE_JUMP_STRENGTH] * scale * getJumpVelocityMultiplier() / JumpPhysics.BLOCK_MODIFIER + entity.getJumpBoost()
        if (forwards <= 0.0f) return
        val yaw = rotation.yaw.rad
        velocity.x += -0.4f * Trigonometry.sin(yaw) * scale
        velocity.z += 0.4f * Trigonometry.cos(yaw) * scale
    }

    override fun getActiveEyeHeight(pose: Poses): Float {
        return entity.dimensions.y * 0.95f
    }

    override fun travel(input: MovementInput) {
        if (entity.health <= 0.0) return
        val passenger = entity.primaryPassenger
        if (passenger == null) {
            airSpeed = 0.02f
            return super.travel(input)
        }
        val rotation = passenger.physics.rotation

        forceSetRotation(EntityRotation(rotation.yaw, rotation.pitch * 0.5f))

        var forwards = passenger.physics().input.forwards
        if (forwards < 0.0f) {
            forwards *= 0.25f
        }
        val sideways = passenger.physics().input.sideways * 0.5f


        if (entity.clientControlled && onGround) {
            if (jumpPending > 0.0f) jump(jumpPending, forwards)
            jumpPending = 0.0f
        }

        this.airSpeed = movementSpeed * 0.1f

        if (entity.clientControlled) {
            movementSpeed = entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat()
            super.travel(MovementInput(forwards = forwards, upwards = input.upwards, sideways = sideways))
        }

        checkBlockCollisions()
    }
}
