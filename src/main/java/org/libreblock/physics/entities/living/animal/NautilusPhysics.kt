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

package org.libreblock.physics.entities.living.animal

import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput

class NautilusPhysics(entity: AbstractNautilus) : LivingEntityPhysics<AbstractNautilus>(entity) {
    override val fluidPushable: Boolean get() = false
    override val inWater: Boolean get() = submersion[WaterFluid] > 0.0

    var dashPending = 0.0f
        private set
    var isJumping = false
        private set

    fun getRiddenSpeed(): Float {
        val factor = if (inWater) 0.0325f else 0.02f
        return factor * entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat()
    }

    fun computeRiddenInput(passenger: PlayerEntity): MovementInput {
        val pInput = passenger.physics().input
        val strafe = pInput.sideways
        var forward = 0.0f
        var up = 0.0f
        if (pInput.forwards != 0.0f) {
            val pitchRad = passenger.physics.rotation.pitch * VanillaMath.DEGREES_TO_RADIANS
            forward = VanillaMath.cos(pitchRad)
            up = -VanillaMath.sin(pitchRad)
            if (pInput.forwards < 0.0f) {
                forward *= -0.5f
                up *= -0.5f
            }
        }
        return MovementInput(forwards = forward, upwards = up, sideways = strafe)
    }

    fun onPlayerJump(strength: Int) {
        if (!entity.isSaddled || entity.dashCooldown > 0 || strength < 0) {
            dashPending = 0.0f
            return
        }
        dashPending = if (strength >= 90) 1.0f else 0.4f + 0.4f * strength / 90.0f
    }

    private fun executeDash(scale: Float, passenger: PlayerEntity) {
        val view = EntityEffects.viewVector(passenger.physics.rotation.pitch, passenger.physics.rotation.yaw)
        val base = if (inWater) 1.2f else 0.5f
        val factor = (base * scale * entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat() * getVelocityMultiplier()).toDouble()
        velocity.x += view.x * factor
        velocity.y += view.y * factor
        velocity.z += view.z * factor
        entity.dashCooldown = DASH_COOLDOWN
        entity.isDashing = true
    }

    override fun travel(input: MovementInput) {
        if (entity.health <= 0.0) return
        val passenger = entity.primaryPassenger as? PlayerEntity
        if (passenger == null) {
            airSpeed = 0.02f
            return super.travel(input)
        }

        val targetYaw = passenger.physics.rotation.yaw
        val targetPitch = passenger.physics.rotation.pitch * 0.5f
        val newYaw = rotation.yaw + EntityAngles.wrap(targetYaw - rotation.yaw) * 0.5f
        setRiddenRotation(newYaw, targetPitch)

        if (!entity.clientControlled) {
            velocity.clear()
            return
        }

        val riddenInput = computeRiddenInput(passenger)
        val riddenSpeed = getRiddenSpeed()
        movementSpeed = riddenSpeed
        airSpeed = riddenSpeed * 0.1f

        if (dashPending > 0.0f && !isJumping) {
            executeDash(dashPending, passenger)
            dashPending = 0.0f
        }

        if (inWater) {
            velocity += riddenInput.getVelocity(riddenSpeed, rotation.yaw)
            move(velocity.unsafe)
            velocity *= 0.9
        } else {
            super.travel(riddenInput)
        }
        checkBlockCollisions()
    }

    companion object {
        const val DASH_COOLDOWN = 40
    }
}
