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
package org.libreblock.data.entities.entities.npc.villager

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.spread
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.npc.villager.data.VillagerData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Villager(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractVillager(session, entityType, data, position, rotation) {
    private val ANGRY = minecraft("angry_villager")
    private val SPLASH = minecraft("splash")

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            12 -> spread(EntityEffects.HEART, 5, 1.0)
            13 -> spread(ANGRY, 5, 1.0)
            14 -> spread(EntityEffects.HAPPY_VILLAGER, 5, 1.0)
            42 -> spread(SPLASH, 5, 1.0)
            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val villagerData: VillagerData?
        get() = data.get(VILLAGER_DATA_DATA, null) ?: defaultVillagerData

    private val defaultVillagerData by lazy { VillagerData.default(session) }

    var unhappyCounter = 0

    /** Villager tick (entity/mob-client-ticks 44). */
    override fun tick() {
        super.tick()
        if (unhappyCounter > 0) unhappyCounter--
    }

    companion object : EntityFactory<Villager> {
        override val identifier = minecraft("villager")
        private val VILLAGER_DATA_DATA = EntityDataField("VILLAGER_VILLAGER_DATA")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Villager {
            return Villager(session, entityType, data, position, rotation)
        }
    }
}
