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

package org.libreblock.physics.entities.vehicle.horse

import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.mutedSound
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.JumpPhysics.getBlockJumpFactor
import org.libreblock.physics.parts.JumpPhysics.getJumpBoost
import org.libreblock.physics.parts.JumpPhysics.jumpMultiplier
import org.libreblock.physics.parts.JumpPhysics.jumpPower
import kotlin.math.sqrt

class CamelPhysics(entity: Camel) : AbstractHorsePhysics<Camel>(entity) {
    private val dashCooldown: Int get() = entity.dashCooldown
    private val refuseToMove: Boolean get() = entity.refusesToMove

    private fun standUp() {
        entity.mutedSound()
        entity.lastPoseTick = entity.session.world.time.age
        entity.data[Entity.POSE_DATA] = Poses.STANDING
    }

    override fun getRiddenSpeed(passenger: PlayerEntity): Float {
        val base = entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat()
        return if (passenger.isSprinting && dashCooldown == 0) base + 0.1f else base
    }

    override fun onPlayerJump(strength: Int) {
        if (!entity.isSaddled || !onGround || refuseToMove || dashCooldown > 0) {
            jumpPending = 0.0f
            return
        }
        jumpPending = jumpMultiplier(strength)
    }

    override fun executeJump(scale: Float, forwards: Float) {
        val view = EntityEffects.viewVector(rotation.pitch, rotation.yaw)
        val hLen = sqrt(view.x * view.x + view.z * view.z)
        val hFactor = (22.2222f * scale * entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat() * getVelocityMultiplier()).toDouble()
        if (hLen > 0.0) {
            velocity.x += (view.x / hLen) * hFactor
            velocity.z += (view.z / hLen) * hFactor
        }
        velocity.y += (1.4285f * scale).toDouble() * jumpPower(entity.attributes[MinecraftAttributes.HORSE_JUMP_STRENGTH], getBlockJumpFactor(), entity.getJumpBoost())
        entity.dashCooldown = DASH_COOLDOWN
        entity.dashing = true
    }

    override fun tickRiddenRotation(passenger: PlayerEntity) {
        if (refuseToMove) return
        super.tickRiddenRotation(passenger)
    }

    override fun computeRiddenInput(passenger: PlayerEntity): MovementInput {
        if (refuseToMove) {
            if (entity.isCamelSitting && !entity.inPoseTransition && passenger.physics().input.forwards > 0.0f) {
                standUp()
            }
            return MovementInput()
        }
        return super.computeRiddenInput(passenger)
    }

    override fun travel(input: MovementInput) {
        if (refuseToMove && onGround && entity.clientControlled) {
            velocity.x = 0.0
            velocity.z = 0.0
        }
        if (refuseToMove) {
            jumpPending = 0.0f
        }
        super.travel(if (refuseToMove) MovementInput() else input)
    }

    companion object {
        const val DASH_COOLDOWN = 55
    }
}
