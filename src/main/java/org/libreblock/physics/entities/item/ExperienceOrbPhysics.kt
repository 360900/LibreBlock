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

package org.libreblock.physics.entities.item

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.base.BlockBase
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.physics.entities.EntityPhysics
import java.util.*
import kotlin.math.sqrt

/** Experience orb client simulation (entity/client-entities 36). */
class ExperienceOrbPhysics(entity: ExperienceOrb) : EntityPhysics<ExperienceOrb>(entity) {
    private val synchronized = Random()
    private var first = true
    var target: PlayerEntity? = null
        private set
    var age = 0
        private set

    override fun getGravity(vertical: Double) = if (entity.hasGravity) 0.03 else 0.0
    override fun pushedSpeedFactor() = blockSpeedFactor(ItemEntityPhysics.LOW_OFFSET)

    private fun blockPosition() = BlockPosition(position.x.floor.clampX(), position.y.floor.clampY(), position.z.floor.clampZ())

    private fun updateTarget() {
        val target = this.target
        if (target != null && !target.removed && target.gamemode != Gamemodes.SPECTATOR && Vec3dUtil.distance2(target.physics.position, position) <= 64.0) return
        val nearest = entity.session.world.entities.getClosestInRadius(position, 8.0) { it is PlayerEntity } as PlayerEntity?
        this.target = nearest?.takeIf { it.gamemode != Gamemodes.SPECTATOR && !it.isDeadOrDying }
    }

    /** Velocity gained towards [target] (entity/client-entities 36). */
    fun follow(target: Vec3d) {
        val delta = target - position
        val length = sqrt(delta.length2())
        if (length == 0.0) return
        val strength = 1.0 - length / 8.0
        velocity += delta / length * (strength * strength * 0.1)
    }

    override fun tick() {
        if (first) {
            first = false
            return
        }
        entity.baseTickFire()
        sprintParticles()
        submersion.tick()
        val aabb = this.aabb
        val colliding = aabb != null && !entity.session.world.isSpaceEmpty(entity, aabb)
        if (submersion.eye is WaterFluid) {
            velocity.x *= 0.99
            velocity.y = minOf(velocity.y + 5.0E-4, 0.06)
            velocity.z *= 0.99
        } else if (!colliding && entity.hasGravity) {
            velocity.y -= 0.03
        }
        if (entity.session.world[blockPosition()]?.block?.nullCast<FluidHolder>()?.fluid is LavaFluid) {
            synchronized.setSeed((entity.uuid?.leastSignificantBits ?: 0L) xor entity.session.world.time.age)
            velocity.x = ((synchronized.nextFloat() - synchronized.nextFloat()) * 0.2f).toDouble()
            velocity.y = 0.2f.toDouble()
            velocity.z = ((synchronized.nextFloat() - synchronized.nextFloat()) * 0.2f).toDouble()
        }
        updateTarget()
        target?.let { follow(it.physics.position.plus(y = it.eyeHeight / 2.0)) }

        val vertical = velocity.y
        move()
        var drag = 0.98
        if (onGround) drag *= (entity.session.world[BlockPosition(position.x.floor.clampX(), (position.y - 0.999999).floor.clampY(), position.z.floor.clampZ())]?.block?.friction ?: BlockBase.DEFAULT_FRICTION).toDouble()
        velocity *= drag
        if (onGround && vertical < -0.03) velocity.y = -vertical * 0.4
        if (++age >= LIFETIME) entity.discard()
    }

    companion object {
        const val LIFETIME = 6000
    }
}
