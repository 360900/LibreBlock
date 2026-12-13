/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.SkeletonHorse
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.JumpPhysics.getBlockJumpFactor
import org.libreblock.physics.parts.JumpPhysics.getJumpBoost
import org.libreblock.physics.parts.JumpPhysics.jumpPower
import org.libreblock.physics.parts.climbing.ClimbablePhysics

abstract class AbstractHorsePhysics<E : AbstractHorse>(entity: E) : LivingEntityPhysics<E>(entity), ClimbablePhysics {
    override fun canClimb() = false

    override val waterSlowdown: Float
        get() = if (entity is SkeletonHorse) 0.96f else super.waterSlowdown

    var jumpPending = 0.0f
        protected set
    var isJumping = false
        protected set
    var allowStandSliding = false
        protected set

    open fun onPlayerJump(strength: Int) {
        if (!entity.isSaddled) return
        if (strength < 0) {
            jumpPending = 0.0f
            return
        }
        jumpPending = if (strength >= 90) 1.0f else 0.4f + 0.4f * strength / 90.0f
        allowStandSliding = true
        if (entity.rears && entity.clientControlled && entity.hasAi) {
            entity.isEating = false
            entity.isRearing = true
            entity.standCounter = REARING_TICKS
        }
    }

    protected open fun executeJump(scale: Float, forwards: Float) {
        velocity.y = jumpPower(entity.attributes[MinecraftAttributes.HORSE_JUMP_STRENGTH], getBlockJumpFactor(), entity.getJumpBoost(), scale).toDouble()
        isJumping = true
        if (forwards <= 0.0f) return
        val yaw = rotation.yaw * VanillaMath.DEGREES_TO_RADIANS
        velocity.x += (-0.4f * VanillaMath.sin(yaw) * scale).toDouble()
        velocity.z += (0.4f * VanillaMath.cos(yaw) * scale).toDouble()
    }

    open fun getRiddenSpeed(passenger: PlayerEntity): Float = entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat()

    override fun getActiveEyeHeight(pose: Poses): Float {
        return entity.dimensions.y * 0.95f
    }

    override fun tick() {
        if (!entity.isRearing) allowStandSliding = false
        super.tick()
    }

    protected open fun tickRiddenRotation(passenger: PlayerEntity) {
        setRiddenRotation(passenger.physics.rotation.yaw, passenger.physics.rotation.pitch * 0.5f)
    }

    open fun computeRiddenInput(passenger: PlayerEntity): MovementInput {
        var forwards = passenger.physics().input.forwards
        if (forwards <= 0.0f) {
            forwards *= 0.25f
        }
        var sideways = passenger.physics().input.sideways * 0.5f
        if (onGround && jumpPending == 0.0f && entity.isRearing && !allowStandSliding) {
            forwards = 0.0f
            sideways = 0.0f
        }
        return MovementInput(forwards = forwards, upwards = 0.0f, sideways = sideways)
    }

    override fun travel(input: MovementInput) {
        if (entity.health <= 0.0) return
        val passenger = entity.primaryPassenger as? PlayerEntity
        if (passenger == null) {
            airSpeed = 0.02f
            return super.travel(input)
        }

        tickRiddenRotation(passenger)
        val riddenInput = computeRiddenInput(passenger)

        if (entity.clientControlled) {
            val riddenSpeed = getRiddenSpeed(passenger)
            movementSpeed = riddenSpeed
            airSpeed = riddenSpeed * 0.1f

            if (jumpPending > 0.0f && !isJumping && onGround) {
                executeJump(jumpPending, riddenInput.forwards)
                jumpPending = 0.0f
            }

            super.travel(MovementInput(forwards = riddenInput.forwards, upwards = input.upwards, sideways = riddenInput.sideways))

            if (onGround) {
                jumpPending = 0.0f
                isJumping = false
            }
        } else {
            velocity.clear()
        }

        checkBlockCollisions()
    }

    companion object {
        const val REARING_TICKS = 20
    }
}

class GenericHorsePhysics(entity: AbstractHorse) : AbstractHorsePhysics<AbstractHorse>(entity)
