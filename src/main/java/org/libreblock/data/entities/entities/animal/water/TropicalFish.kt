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
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class TropicalFish(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractSchoolingFish(session, entityType, data, position, rotation) {

    val packed: Int
        get() = data.get(VARIANT_DATA, 0)

    @get:SynchronizedEntityData
    val variant: TropicalFishVariants
        get() {
            val pattern = packed and 0xFFFF
            val index = (pattern ushr 8) and 0xFF
            val size = pattern and 0xFF
            if (index !in 0..5 || size !in 0..1) return TropicalFishVariants.KOB
            return TropicalFishVariants.VALUES[index + size * 6]
        }

    @get:SynchronizedEntityData
    val baseColor: DyeColors
        get() = DyeColors.VALUES.getOrNull((packed ushr 16) and 0xFF) ?: DyeColors.WHITE

    @get:SynchronizedEntityData
    val patternColor: DyeColors
        get() = DyeColors.VALUES.getOrNull((packed ushr 24) and 0xFF) ?: DyeColors.WHITE


    enum class TropicalFishVariants {
        KOB,
        SUN_STREAK,
        SNOOPER,
        DASHER,
        BRINELY,
        SPOTTY,
        FLOPPER,
        STRIPEY,
        GLITTER,
        BLOCKFISH,
        BETTY,
        CLAYFISH,
        ;

        companion object : ValuesEnum<TropicalFishVariants> {
            override val VALUES: Array<TropicalFishVariants> = values()
            override val NAME_MAP: Map<String, TropicalFishVariants> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<TropicalFish> {
        override val identifier = minecraft("tropical_fish")
        private val VARIANT_DATA = EntityDataField("TROPICAL_FISH_VARIANT")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): TropicalFish {
            return TropicalFish(session, entityType, data, position, rotation)
        }
    }
}
