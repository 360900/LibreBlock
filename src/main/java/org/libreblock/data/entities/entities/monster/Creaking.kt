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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

class Creaking(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val canMove: Boolean
        get() = data.getBoolean(CAN_MOVE_DATA, true)

    @get:SynchronizedEntityData
    val isActive: Boolean
        get() = data.getBoolean(ACTIVE_DATA, false)

    @get:SynchronizedEntityData
    val isTearingDown: Boolean
        get() = data.getBoolean(TEARING_DOWN_DATA, false)

    @get:SynchronizedEntityData
    val home: BlockPosition?
        get() = data.get(HOME_DATA, null)

    companion object : EntityFactory<Creaking> {
        override val identifier = minecraft("creaking")
        private val CAN_MOVE_DATA = EntityDataField("CREAKING_CAN_MOVE")
        private val ACTIVE_DATA = EntityDataField("CREAKING_ACTIVE")
        private val TEARING_DOWN_DATA = EntityDataField("CREAKING_TEARING_DOWN")
        private val HOME_DATA = EntityDataField("CREAKING_HOME")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Creaking {
            return Creaking(session, entityType, data, position, rotation)
        }
    }
}
