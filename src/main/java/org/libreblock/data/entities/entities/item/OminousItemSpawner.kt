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
package org.libreblock.data.entities.entities.item

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class OminousItemSpawner(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val acceptsPassengers: Boolean get() = false
    /** Ominous item spawner client tick (entity/client-entities 49d). */
    override fun tick() {
        baseTickFire()
        super.tick()
        if (session.world.time.age % 5L != 0L) return
        val position = physics.position
        repeat(1 + random.nextInt(3)) {
            val offset = Vec3d(0.4 * (random.nextGaussian() - random.nextGaussian()), 0.4 * (random.nextGaussian() - random.nextGaussian()), 0.4 * (random.nextGaussian() - random.nextGaussian()))
            particle(OMINOUS_SPAWNING, position, (position + offset) - position)
        }
    }


    @get:SynchronizedEntityData
    val item: ItemStack? by data(ITEM_DATA, null)

    companion object : EntityFactory<OminousItemSpawner> {
        private val OMINOUS_SPAWNING = minecraft("ominous_spawning")
        override val identifier = minecraft("ominous_item_spawner")
        private val ITEM_DATA = EntityDataField("OMINOUS_ITEM_SPAWNER_ITEM")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): OminousItemSpawner {
            return OminousItemSpawner(session, entityType, data, position, rotation)
        }
    }
}
