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

package org.libreblock.physics.parts

import de.bixilon.kmath.vec.vec3.d.MVec3d
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.physics.entities.living.LivingEntityPhysics

object JumpPhysics {
    const val POTION_MODIFIER = 0.1f
    const val SPRINT_BOOST = 0.2f

    fun LivingEntity.getJumpBoost(): Float {
        val effect = effects[MovementEffect.JumpBoost] ?: return 0.0f
        return POTION_MODIFIER * (effect.amplifier + 1)
    }

    fun LivingEntityPhysics<*>.getBlockJumpFactor(): Float {
        val factor = positionInfo.state?.block?.jumpBoost ?: 1.0f
        if (factor != 1.0f) return factor
        return getOnState(EntityPhysics.FRICTION_OFFSET)?.block?.jumpBoost ?: 1.0f
    }

    fun LivingEntityPhysics<*>.getJumpPower(): Double {
        return (entity.attributes[MinecraftAttributes.HORSE_JUMP_STRENGTH].toFloat() * getBlockJumpFactor() + entity.getJumpBoost()).toDouble()
    }

    fun LivingEntityPhysics<*>.applySprintJump(velocity: MVec3d) {
        if (!entity.isSprinting) return

        val yaw = rotation.yaw * VanillaMath.DEGREES_TO_RADIANS
        velocity.x += -VanillaMath.sin(yaw) * SPRINT_BOOST
        velocity.z += VanillaMath.cos(yaw) * SPRINT_BOOST
    }

    fun LivingEntityPhysics<*>.addJumpVelocity() {
        val power = getJumpPower()
        if (power <= 1.0E-5) return
        val velocity = MVec3d(velocity.x, maxOf(power, velocity.y), velocity.z)

        applySprintJump(velocity)

        this.velocity.put(velocity)
    }
}
