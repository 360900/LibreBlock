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
package org.libreblock.data.entities.entities.animal.water

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Ageable
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Tadpole(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractFish(session, entityType, data, position, rotation), Ageable {
    override val isBaby: Boolean get() = true

    @get:SynchronizedEntityData
    override var ageLocked: Boolean
        get() = data.getBoolean(AGE_LOCKED_DATA, false)
        set(value) {
            data[AGE_LOCKED_DATA] = value
        }

    override var dandelionCooldown = 0

    /** The local age, changed only by interactions (entity/interaction-results 33). */
    var localAge = 0

    override fun movementStep() {
        tickDandelion()
        super.movementStep()
    }

    companion object : EntityFactory<Tadpole> {
        override val identifier = minecraft("tadpole")
        private val AGE_LOCKED_DATA = EntityDataField("TADPOLE_AGE_LOCKED")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Tadpole {
            return Tadpole(session, entityType, data, position, rotation)
        }
    }
}
