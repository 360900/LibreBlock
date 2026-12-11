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
package org.libreblock.data.entities.entities.animal.horse

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

open class Llama(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractChestedHorse(session, entityType, data, position, rotation) {
    override val leashOffset: Vec3d get() = leashOffset(0.75f * eyeHeight, 0.5f * dimensions.x)
    override val quadLeash: QuadLeash? get() = null

    override val primaryPassenger: LivingEntity? get() = null

    @get:SynchronizedEntityData
    val strength: Int
        get() = data.get(STRENGTH_DATA, 0)

    @get:SynchronizedEntityData
    val carpetColor: Int
        get() = data.get(CARPET_COLOR_DATA, -1)

    @get:SynchronizedEntityData
    val variant: LlamaVariant
        get() = LlamaVariant.VALUES[data.get(VARIANT_DATA, 0).coerceIn(0, 3)]


    enum class LlamaVariant {
        CREAMY,
        WHITE,
        BROWN,
        GRAY,
        ;

        companion object : ValuesEnum<LlamaVariant> {
            override val VALUES: Array<LlamaVariant> = values()
            override val NAME_MAP: Map<String, LlamaVariant> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<Llama> {
        override val identifier = minecraft("llama")
        private val STRENGTH_DATA = EntityDataField("LLAMA_STRENGTH")
        private val CARPET_COLOR_DATA = EntityDataField("LLAMA_CARPET_COLOR")
        private val VARIANT_DATA = EntityDataField("LLAMA_VARIANT")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Llama {
            return Llama(session, entityType, data, position, rotation)
        }
    }
}
