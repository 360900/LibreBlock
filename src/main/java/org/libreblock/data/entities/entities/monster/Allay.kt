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
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.spread
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.PathfinderMob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Allay(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : PathfinderMob(session, entityType, data, position, rotation) {
    override val leashOffset: Vec3d get() = leashOffset(0.6f * eyeHeight, 0.1f * dimensions.x)

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            18 -> spread(EntityEffects.HEART, 3, 0.5)
            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val isDancing: Boolean
        get() = data.getBoolean(IS_DANCING_DATA, false)

    @get:SynchronizedEntityData
    val canDuplicate: Boolean
        get() = data.getBoolean(CAN_DUPLICATE_DATA, true)

    companion object : EntityFactory<Allay> {
        override val identifier = minecraft("allay")
        private val IS_DANCING_DATA = EntityDataField("IS_DANCING")
        private val CAN_DUPLICATE_DATA = EntityDataField("CAN_DUPLICATE")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Allay {
            return Allay(session, entityType, data, position, rotation)
        }
    }
}
