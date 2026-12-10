/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.map

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import kotlin.collections.Map

/** `Map decoration type` registry ids. */
enum class MapPinTypes {
    PLAYER,
    FRAME,
    RED_MARKER,
    BLUE_MARKER,
    TARGET_X,
    TARGET_POINT,
    PLAYER_OFF_MAP,
    PLAYER_OFF_LIMITS,
    MANSION,
    MONUMENT,
    BANNER_WHITE,
    BANNER_ORANGE,
    BANNER_MAGENTA,
    BANNER_LIGHT_BLUE,
    BANNER_YELLOW,
    BANNER_LIME,
    BANNER_PINK,
    BANNER_GRAY,
    BANNER_LIGHT_GRAY,
    BANNER_CYAN,
    BANNER_PURPLE,
    BANNER_BLUE,
    BANNER_BROWN,
    BANNER_GREEN,
    BANNER_RED,
    BANNER_BLACK,
    RED_X,
    VILLAGE_DESERT,
    VILLAGE_PLAINS,
    VILLAGE_SAVANNA,
    VILLAGE_SNOWY,
    VILLAGE_TAIGA,
    JUNGLE_TEMPLE,
    SWAMP_HUT,
    TRIAL_CHAMBERS,
    ABANDONED_CAMP,
    ANCIENT_CITY,
    DESERT_PYRAMID,
    MINESHAFT,
    OCEAN_RUIN_WARM,
    ;

    companion object : ValuesEnum<MapPinTypes> {
        override val VALUES: Array<MapPinTypes> = values()
        override val NAME_MAP: Map<String, MapPinTypes> = EnumUtil.getEnumValues(VALUES)
    }
}
