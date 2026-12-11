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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.climbing.ClimbablePhysics

class HappyGhastPhysics(entity: HappyGhast) : LivingEntityPhysics<HappyGhast>(entity), ClimbablePhysics {
    override fun canClimb() = false
    override val skipsFluidStepOut: Boolean get() = true

    override fun fall(movement: Double, onGround: Boolean, state: BlockState?, landingPosition: BlockPosition) {
        fallDistance = 0.0f
    }

    fun getFlyingTravelSpeed(): Float = entity.attributes[MinecraftAttributes.FLYING_SPEED].toFloat() * 5.0f / 3.0f

    fun computeRiddenInput(passenger: PlayerEntity): Vec3d {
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
        if (pInput.jumping) {
            up += 0.5f
        }
        val scale = 3.9f.toDouble() * entity.attributes[MinecraftAttributes.FLYING_SPEED]
        return Vec3d(strafe.toDouble() * scale, up.toDouble() * scale, forward.toDouble() * scale)
    }

    override fun travel(input: MovementInput) {
        if (entity.health <= 0.0) return
        val passenger = entity.primaryPassenger as? PlayerEntity
        if (passenger == null) {
            velocity.clear()
            return
        }

        val targetYaw = passenger.physics.rotation.yaw
        val targetPitch = passenger.physics.rotation.pitch * 0.5f
        val newYaw = rotation.yaw + EntityAngles.wrap(targetYaw - rotation.yaw) * 0.08f
        setRiddenRotation(newYaw, targetPitch)

        if (!entity.clientControlled) {
            velocity.clear()
            return
        }

        val riddenInput = computeRiddenInput(passenger)
        val travelSpeed = getFlyingTravelSpeed()
        velocity += MovementInput.getRelativeVelocity(riddenInput, travelSpeed, rotation.yaw)
        move(velocity.unsafe)

        val drag = when {
            submersion[LavaFluid] > 0.0 -> 0.5
            submersion[WaterFluid] > 0.0 -> 0.8
            else -> 0.91
        }
        velocity *= drag
    }
}
