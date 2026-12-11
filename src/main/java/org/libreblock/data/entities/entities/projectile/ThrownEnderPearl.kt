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
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.BlockHit
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession

class ThrownEnderPearl(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : ThrowableItemProjectile(session, entityType, data, position, rotation) {
    override val defaultItemType: ResourceLocation
        get() = DEFAULT_ITEM

    /** Hit burst (entity/mob-client-ticks 12). */
    private fun burst() = repeat(32) {
        particle(PORTAL, physics.position.plus(y = random.nextDouble() * 2.0), Vec3d(random.nextGaussian(), 0.0, random.nextGaussian()))
    }

    override fun onHitEntity(entity: Entity) = burst()

    override fun onHitBlock(hit: BlockHit) {
        super.onHitBlock(hit)
        burst()
    }

    companion object : EntityFactory<ThrownEnderPearl> {
        private val PORTAL = minecraft("portal")
        private val DEFAULT_ITEM = minecraft("ender_pearl")
        override val identifier = minecraft("ender_pearl")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ThrownEnderPearl {
            return ThrownEnderPearl(session, entityType, data, position, rotation)
        }
    }
}
