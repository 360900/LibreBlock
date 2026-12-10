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

package org.libreblock.data.colors

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.assets.minecraft.MinecraftPackFormat.FLATTENING
import org.libreblock.data.text.formatting.color.RGBColor

enum class DyeColors(val rgb: RGBColor) {
    WHITE(RGBColor(0xF9FFFE)),
    ORANGE(RGBColor(0xF9801D)),
    MAGENTA(RGBColor(0xC74EBD)),
    LIGHT_BLUE(RGBColor(0x3AB3DA)),
    YELLOW(RGBColor(0xFED83D)),
    LIME(RGBColor(0x80C71F)),
    PINK(RGBColor(0xF38BAA)),
    GRAY(RGBColor(0x474F52)),
    LIGHT_GRAY(RGBColor(0x9D9D97)),
    CYAN(RGBColor(0x169C9C)),
    PURPLE(RGBColor(0x8932B8)),
    BLUE(RGBColor(0x3C44AA)),
    BROWN(RGBColor(0x835432)),
    GREEN(RGBColor(0x5E7C16)),
    RED(RGBColor(0xB02E26)),
    BLACK(RGBColor(0x1D1D21)),
    ;

    companion object : ValuesEnum<DyeColors> {
        override val VALUES: Array<DyeColors> = values()
        override val NAME_MAP: Map<String, DyeColors> = EnumUtil.getEnumValues(VALUES)


        fun DyeColors.name(packFormat: Int) = when {
            packFormat < FLATTENING && this == LIGHT_GRAY -> "silver"
            else -> name.lowercase()
        }
    }
}
