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

import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput

class StriderPhysics(entity: Strider) : LivingEntityPhysics<Strider>(entity) {

    fun getRiddenSpeed(): Float {
        val factor = if (entity.isSuffocating) 0.35 else 0.55
        return (entity.attributes[MinecraftAttributes.MOVEMENT_SPEED] * factor * entity.steering.boostFactor()).toFloat()
    }

    override fun travel(input: MovementInput) {
        val primary = entity.primaryPassenger
        if (primary !is PlayerEntity) {
            airSpeed = 0.02f
            super.travel(input)
        } else {
            if (entity.clientControlled) {
                setRiddenRotation(primary.physics.rotation.yaw, primary.physics.rotation.pitch * 0.5f)
                val speed = getRiddenSpeed()
                movementSpeed = speed
                airSpeed = speed * 0.1f
                super.travel(MovementInput(forwards = 1.0f))
            } else {
                velocity.clear()
            }
            checkBlockCollisions()
        }
        if (entity.attachment.passengers.isNotEmpty()) entity.steering.tickBoost()
    }
}
