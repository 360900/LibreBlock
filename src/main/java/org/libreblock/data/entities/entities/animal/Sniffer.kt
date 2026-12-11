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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Sniffer(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override val quadLeash: QuadLeash get() = QuadLeash.SNIFFER

    override val maxHeadTurn: Float get() = 50.0f

    override fun die() {
        data[STATE] = States.IDLE
        super.die()
    }

    @get:SynchronizedEntityData
    val state: States
        get() = data.get(STATE, States.IDLE)

    @get:SynchronizedEntityData
    val finishDigTime: Int
        get() = data.get(FINISH_DIG_TIME, 0)

    override val dimensions: Vec2f
        get() {
            if (state != States.DIGGING) return super.dimensions
            val age = if (isBabyForSize) 0.5f else 1.0f
            return Vec2f(type.width, type.height - 0.4f) * age * sizeScale
        }

    override val eyeHeight: Float
        get() = if (state == States.DIGGING) (if (isBabyForSize) 0.405f else 0.81f) * sizeScale else super.eyeHeight

    enum class States {
        IDLE,
        HAPPY,
        SCENTING,
        SNIFFING,
        SEARCHING,
        DIGGING,
        RISING,
        ;

        companion object : ValuesEnum<States> {
            override val VALUES: Array<States> = values()
            override val NAME_MAP: Map<String, States> = EnumUtil.getEnumValues(VALUES)
        }
    }
    companion object : EntityFactory<Sniffer> {
        override val identifier = minecraft("sniffer")
        private val STATE = EntityDataField("STATE")
        private val FINISH_DIG_TIME = EntityDataField("FINISH_DIG_TIME")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Sniffer {
            return Sniffer(session, entityType, data, position, rotation)
        }
    }
}
