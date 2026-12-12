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
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class ShulkerBullet(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {
    override val hasGravity: Boolean get() = false

    override fun setVelocityFromPacket(velocity: Vec3d) = physics.velocity.put(velocity)

    /** Shulker bullet client tick (entity/client-entities 44). */
    override fun tick() {
        baseTickFire()
        val physics = physics
        physics.submersion.tick()
        val motion = Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z)
        physics.forceTeleport(physics.position + motion)
        physics.checkBlockCollisions()
        ProjectileMotion.ruleB(motion, physics.oldRotation, 0.5f)?.let { physics.forceSetRotation(it) }
        val position = physics.position
        particle(END_ROD, Vec3d(position.x - motion.x, position.y - motion.y + 0.15, position.z - motion.z))
    }


    override val showsFire: Boolean get() = false

    override fun rendersAt(distance2: Double, viewScale: Double) = distance2 < 16384.0

    companion object : EntityFactory<ShulkerBullet> {
        private val END_ROD = minecraft("end_rod")
        override val identifier = minecraft("shulker_bullet")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ShulkerBullet {
            return ShulkerBullet(session, entityType, data, position, rotation)
        }
    }
}
