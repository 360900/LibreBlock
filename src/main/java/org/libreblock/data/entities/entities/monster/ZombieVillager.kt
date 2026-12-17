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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.npc.villager.data.VillagerData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class ZombieVillager(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Zombie(session, entityType, data, position, rotation) {
    private val CURE = minecraft("entity.zombie_villager.cure")

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            16 -> if (!isSilent) localSound(CURE, physics.position.plus(y = eyeHeight.toDouble()), 1.0f + random.nextFloat(), 0.3f + random.nextFloat() * 0.7f)
            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val isConverting: Boolean
        get() = data.getBoolean(IS_CONVERTING_DATA, false)

    @get:SynchronizedEntityData
    val villagerData: VillagerData?
        get() = data.get(VILLAGER_DATA_DATA, null) ?: defaultVillagerData

    private val defaultVillagerData by lazy {
        val professions = session.registries.villagerProfession.toList()
        VillagerData(minecraft("plains"), professions[random.nextInt(professions.size)], 1)
    }


    companion object : EntityFactory<ZombieVillager> {
        override val identifier = minecraft("zombie_villager")
        private val IS_CONVERTING_DATA = EntityDataField("ZOMBIE_VILLAGER_IS_CONVERTING")
        private val VILLAGER_DATA_DATA = EntityDataField("ZOMBIE_VILLAGER_DATA")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ZombieVillager {
            return ZombieVillager(session, entityType, data, position, rotation)
        }
    }
}
