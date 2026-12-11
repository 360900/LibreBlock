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
package org.libreblock.data.entities.entities.monster.piglin

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.hoglin.Hoglin
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Piglin(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractPiglin(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    override val isImmuneToZombification: Boolean
        get() = data.getBoolean(IMMUNE_TO_ZOMBIFICATION_DATA, false)

    @get:SynchronizedEntityData
    val isBaby: Boolean
        get() = data.getBoolean(IS_BABY_DATA, false)

    override val isBabyForSize: Boolean get() = isBaby

    /** entity/interpolation-tracking 40e. */
    override fun redirectMount(vehicle: Entity): Entity {
        if (!isBaby || vehicle.type.identifier != Hoglin.identifier) return vehicle
        val first = vehicle.attachment.firstPassenger ?: return vehicle
        return first.attachment.firstPassenger ?: first
    }

    @get:SynchronizedEntityData
    val isChargingCrossbow: Boolean
        get() = data.getBoolean(IS_CHARGING_CROSSBOW_DATA, false)

    @get:SynchronizedEntityData
    val isDancing: Boolean
        get() = data.getBoolean(IS_DANCING_DATA, false)


    init {
        data.observe<Any>(IS_BABY_DATA) { refreshDimensions() }
    }

    companion object : EntityFactory<Piglin> {
        override val identifier = minecraft("piglin")
        private val IMMUNE_TO_ZOMBIFICATION_DATA = EntityDataField("PIGLIN_IMMUNE_TO_ZOMBIFICATION")
        val IS_BABY_DATA = EntityDataField("PIGLIN_IS_BABY")
        private val IS_CHARGING_CROSSBOW_DATA = EntityDataField("PIGLIN_IS_CHARGING_CROSSBOW")
        private val IS_DANCING_DATA = EntityDataField("PIGLIN_IS_DANCING")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Piglin {
            return Piglin(session, entityType, data, position, rotation)
        }
    }
}
