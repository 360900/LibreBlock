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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.PathfinderMob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class CopperGolem(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : PathfinderMob(session, entityType, data, position, rotation) {
    override val leashOffset: Vec3d get() = leashOffset(0.75f * eyeHeight, 0.0f)

    @get:SynchronizedEntityData
    val oxidation: Oxidation
        get() = Oxidation.VALUES.getOrElse(data.get(OXIDATION_DATA, 0)) { Oxidation.UNAFFECTED }

    @get:SynchronizedEntityData
    val state: States
        get() = States.VALUES.getOrElse(data.get(STATE_DATA, 0)) { States.IDLE }

    enum class Oxidation {
        UNAFFECTED,
        EXPOSED,
        WEATHERED,
        OXIDIZED,
        ;

        companion object : ValuesEnum<Oxidation> {
            override val VALUES: Array<Oxidation> = values()
            override val NAME_MAP: Map<String, Oxidation> = EnumUtil.getEnumValues(VALUES)
        }
    }

    enum class States {
        IDLE,
        GETTING_ITEM,
        GETTING_NO_ITEM,
        DROPPING_ITEM,
        DROPPING_NO_ITEM,
        ;

        companion object : ValuesEnum<States> {
            override val VALUES: Array<States> = values()
            override val NAME_MAP: Map<String, States> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<CopperGolem> {
        override val identifier = minecraft("copper_golem")
        private val OXIDATION_DATA = EntityDataField("COPPER_GOLEM_OXIDATION")
        private val STATE_DATA = EntityDataField("COPPER_GOLEM_STATE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): CopperGolem {
            return CopperGolem(session, entityType, data, position, rotation)
        }
    }
}
