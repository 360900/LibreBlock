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
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Witch(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Raider(session, entityType, data, position, rotation) {
    private val WITCH = minecraft("witch")

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            15 -> {
                val position = physics.position
                val top = position.y + dimensions.y
                var i = 0
                while (i < random.nextInt(35) + 10) {
                    particle(WITCH, Vec3d(position.x + random.nextGaussian() * SPREAD, top + 0.5 + random.nextGaussian() * SPREAD, position.z + random.nextGaussian() * SPREAD))
                    i++
                }
            }

            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val isDrinkingPotion: Boolean
        get() = data.getBoolean(IS_DRINKING_POTION_DATA, false)

    @get:SynchronizedEntityData
    override val isAggressive: Boolean
        get() = data.getBoolean(LEGACY_IS_AGGRESSIVE_DATA, false)

    companion object : EntityFactory<Witch> {
        override val identifier = minecraft("witch")
        private val IS_DRINKING_POTION_DATA = EntityDataField("WITCH_IS_DRINKING_POTION")
        private val LEGACY_IS_AGGRESSIVE_DATA = EntityDataField("LEGACY_WITCH_IS_AGGRESSIVE")
        private val SPREAD = 0.13f.toDouble()

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Witch {
            return Witch(session, entityType, data, position, rotation)
        }
    }
}
