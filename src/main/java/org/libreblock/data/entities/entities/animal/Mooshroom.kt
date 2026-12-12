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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Mooshroom(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Cow(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val variant: MooshroomVariants
        get() = MooshroomVariants.VALUES[data.get(VARIANT_DATA, 0).coerceIn(0, 1)]

    /** The local stew effects as `minecraft:suspicious_stew_effects` entries (entity/interaction-results 37). */
    var stewEffects: List<Map<String, Any?>>? = null


    enum class MooshroomVariants {
        RED,
        BROWN,
        ;

        companion object : ValuesEnum<MooshroomVariants> {
            override val VALUES: Array<MooshroomVariants> = values()
            override val NAME_MAP: Map<String, MooshroomVariants> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<Mooshroom> {
        override val identifier = minecraft("mooshroom")
        private val VARIANT_DATA = EntityDataField("MOOSHROOM_VARIANT")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Mooshroom {
            return Mooshroom(session, entityType, data, position, rotation)
        }
    }
}
