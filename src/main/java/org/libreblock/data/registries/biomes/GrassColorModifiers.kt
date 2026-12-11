/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.biomes

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.gui.rendering.tint.BiomeInfoNoise

enum class GrassColorModifiers {
    NONE,
    DARK_FOREST,
    SWAMP,
    ;

    fun modifyColor(baseRgb: Int, x: Int, z: Int): Int = when (this) {
        NONE -> (0xFF shl 24) or (baseRgb and 0xFFFFFF)
        DARK_FOREST -> (0xFF shl 24) or (((baseRgb and 0xFEFEFE) + 0x28340A) ushr 1)
        SWAMP -> BiomeInfoNoise.swampGrassColor(x, z)
    }

    companion object : ValuesEnum<GrassColorModifiers> {
        override val VALUES = values()
        override val NAME_MAP = EnumUtil.getEnumValues(VALUES)

        val BIOME_MAP = mapOf(
            DefaultBiomes.SWAMP to SWAMP,
            DefaultBiomes.SWAMP_HILLS to SWAMP,

            DefaultBiomes.DARK_FOREST to DARK_FOREST,
            DefaultBiomes.DARK_FOREST_HILLS to DARK_FOREST,
        )

        fun parse(value: Any) = VALUES.firstOrNull { it.name.lowercase() == value } ?: throw IllegalArgumentException("Unknown grass color modifier: $value")
    }
}
