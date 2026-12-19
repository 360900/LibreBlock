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
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class ThrownEyeOfEnder(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val simulatedEverywhere: Boolean get() = true

    /** Eye of ender client tick (entity/client-entities 46). */
    override fun tick() {
        super.tick()
        baseTickFire()
        val physics = physics
        val motion = Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z)
        val next = physics.position + motion
        val origin = next - motion * 0.25
        if (inWater) {
            repeat(4) { particle(ProjectileMotion.BUBBLE, origin, motion) }
        } else {
            particle(PORTAL, Vec3d(origin.x + random.nextDouble() * 0.6 - 0.3, origin.y - 0.5, origin.z + random.nextDouble() * 0.6 - 0.3), motion)
        }
        physics.forceTeleport(next)
    }


    @get:SynchronizedEntityData
    val item get() = if (data.has(ITEM_DATA)) data.get<ItemStack?>(ITEM_DATA, null) else defaultItem
    val defaultItem get() = session.registries.item[DEFAULT_ITEM]?.let { ItemStackUtil.of(it) }

    override fun onAttack(attacker: Entity): Boolean = false

    /** Render distance rule (entity/mob-client-ticks 13). */
    override fun rendersAt(distance2: Double, viewScale: Double) = !EntityDistanceGates.near(age, distance2) && EntityDistanceGates.projectile(distance2, averageEdge)

    companion object : EntityFactory<ThrownEyeOfEnder> {
        private val DEFAULT_ITEM = minecraft("ender_eye")
        private val PORTAL = minecraft("portal")
        override val identifier = minecraft("eye_of_ender")
        private val ITEM_DATA = EntityDataField("THROWN_EYE_OF_ENDER_ITEM")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ThrownEyeOfEnder {
            return ThrownEyeOfEnder(session, entityType, data, position, rotation)
        }
    }
}
