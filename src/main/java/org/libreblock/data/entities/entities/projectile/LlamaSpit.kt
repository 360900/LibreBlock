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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class LlamaSpit(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {
    private fun touchesAir(aabb: AABB): Boolean {
        for (position in aabb.positions()) if (session.world[position].isAir()) return true
        return false
    }

    override fun createPhysics() = object : EntityPhysics<LlamaSpit>(this@LlamaSpit) {
        override fun getGravity(vertical: Double) = if (hasGravity) GRAVITY else 0.0
        override fun getVerticalDrag() = DRAG
    }

    /** Llama spit client tick (entity/client-entities 44). */
    override fun tick() {
        val physics = physics
        physics.tickFluids()
        baseTickFire()
        val motion = Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z)
        handleHit(hitTest(motion))
        val next = physics.position + motion
        physics.forceSetRotation(ProjectileMotion.ruleA(motion, physics.oldRotation))
        val aabb = physics.aabb
        if (inWater || (aabb != null && !touchesAir(aabb))) return discard()
        physics.velocity.put(motion * DRAG)
        if (hasGravity) physics.velocity.y -= GRAVITY
        physics.forceTeleport(next)
    }

    override fun onSpawn(headYaw: Float) {
        super.onSpawn(headYaw)
        val velocity = physics.velocity.unsafe
        for (i in 0 until 7) {
            val k = 0.4 + 0.1 * i
            particle(SPIT, physics.position, Vec3d(velocity.x * k, velocity.y, velocity.z * k))
        }
    }


    companion object : EntityFactory<LlamaSpit> {
        override val identifier = minecraft("llama_spit")
        private val SPIT = minecraft("spit")
        private const val GRAVITY = 0.06
        private val DRAG = 0.99f.toDouble()

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): LlamaSpit {
            return LlamaSpit(session, entityType, data, position, rotation)
        }
    }
}
