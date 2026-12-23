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
package org.libreblock.data.entities.entities.projectile

import org.libreblock.data.entities.entities.EntityDistanceGates
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.bubbles
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession

abstract class ThrowableProjectile(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {
    open val gravity: Double get() = 0.03

    override fun createPhysics() = object : EntityPhysics<ThrowableProjectile>(this@ThrowableProjectile) {
        override fun getGravity(vertical: Double) = if (hasGravity) gravity else 0.0
        override fun getVerticalDrag() = AIR_DRAG
    }

    /** Throwable client tick (entity/client-entities 40). */
    override fun tick() {
        val physics = physics
        if (age == 1) physics.aabb?.positions()?.forEach { position ->
            val state = session.world[position] ?: return@forEach
            (state.block as? BubbleColumnBlock)?.onEntityCollision(this, physics, position, state)
        }
        val velocity = physics.velocity
        if (hasGravity) velocity.y -= gravity
        if (inWater) {
            bubbles(physics.position, Vec3d(velocity.x, velocity.y, velocity.z))
            velocity *= WATER_DRAG
        } else {
            velocity *= AIR_DRAG
        }
        val motion = Vec3d(velocity.x, velocity.y, velocity.z)
        val hit = hitTest(motion)
        physics.forceTeleport(hit?.position ?: (physics.position + motion))
        physics.forceSetRotation(ProjectileMotion.ruleA(motion, physics.oldRotation))
        physics.checkBlockCollisions()
        physics.tickFluids()
        baseTickFire()
        handleHit(hit)
    }

    /** Render distance rule (entity/mob-client-ticks 13). */
    override fun rendersAt(distance2: Double, viewScale: Double) = !EntityDistanceGates.near(age, distance2) && EntityDistanceGates.projectile(distance2, averageEdge)

    companion object {
        val WATER_DRAG = 0.8f.toDouble()
        val AIR_DRAG = 0.99f.toDouble()
    }
}
