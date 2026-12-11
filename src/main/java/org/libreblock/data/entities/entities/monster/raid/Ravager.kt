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
package org.libreblock.data.entities.entities.monster.raid

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Ravager(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Raider(session, entityType, data, position, rotation) {
    var attackTicks = 0
        private set
    var stunned = 0
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            4 -> attackTicks = 10
            39 -> stunned = 40
            69 -> roar()
        }
        return super.handleEvent(id) || id == 4 || id == 39 || id == 69
    }

    private fun roar() {
        val aabb = physics.aabb ?: return
        val center = (aabb.min + aabb.max) * 0.5
        repeat(40) { particle(EntityEffects.POOF, center, Vec3d(random.nextGaussian() * 0.2, random.nextGaussian() * 0.2, random.nextGaussian() * 0.2)) }
        val area = aabb.grow(4.0)
        for (entity in session.world.entities.getInRadius(center, RANGE) { it is LivingEntity && it !is Ravager && it.isAlive && it.isLocallyAuthoritative && it.physics.aabb?.intersects(area) == true }) {
            val x = entity.physics.position.x - physics.position.x
            val z = entity.physics.position.z - physics.position.z
            val q = maxOf(x * x + z * z, 0.001)
            entity.physics.velocity += Vec3d(x / q * 4.0, 0.2, z / q * 4.0)
        }
    }

    override val maxHeadTurn: Float get() = 45.0f

    companion object : EntityFactory<Ravager> {
        private const val RANGE = 16.0
        override val identifier = minecraft("ravager")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Ravager {
            return Ravager(session, entityType, data, position, rotation)
        }
    }
}
