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

package org.libreblock.physics.entities.item

import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.registries.blocks.base.BlockBase
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.physics.PhysicsConstants
import org.libreblock.physics.entities.EntityPhysics

class ItemEntityPhysics(entity: ItemEntity) : EntityPhysics<ItemEntity>(entity) {
    override fun getGravity(vertical: Double) = if (entity.hasGravity) -GRAVITY else 0.0
    override fun pushedSpeedFactor() = blockSpeedFactor(LOW_OFFSET)

    private fun updateFluidVelocity(friction: Double) {
        this.velocity.x *= friction
        if (this.velocity.y < 0.06) this.velocity.y += 5.0E-4
        this.velocity.z *= friction
    }

    private fun updateVelocity() {
        when {
            submersion[WaterFluid] > FLUID_THRESHOLD -> updateFluidVelocity(0.99)
            submersion[LavaFluid] > FLUID_THRESHOLD -> updateFluidVelocity(0.95)
            entity.hasGravity -> this.velocity.y += GRAVITY
        }
    }

    private fun updateFriction() {
        var friction = PhysicsConstants.AIR_RESISTANCEf
        if (onGround) {
            val frictionPosition = BlockPosition(position.x.floor.clampX(), (position.y - 0.999999).floor.clampY(), position.z.floor.clampZ())
            friction *= entity.session.world[frictionPosition]?.block?.friction ?: BlockBase.DEFAULT_FRICTION
        }
        this.velocity.x *= friction
        this.velocity.y *= PhysicsConstants.AIR_RESISTANCE
        this.velocity.z *= friction
        if (onGround && velocity.y < 0.0) velocity.y *= -0.5
    }

    override fun tick() {
        entity.baseTickFire()
        tickOldPosition = position
        tickFluids()

        updateVelocity()
        val velocity = this.velocity
        if (!onGround || (velocity.x * velocity.x + velocity.z * velocity.z) > 9.999999747378752E-6 || (entity.age + (entity.id ?: 0)) % 4 == 0) {
            move()
            updateFriction()
        } else {
            checkBlockCollisions()
        }
        submersion.tick()
    }

    companion object {
        const val GRAVITY = -0.04
        const val LOW_OFFSET = 0.999999f
        const val FLUID_THRESHOLD = 0.1
    }
}
