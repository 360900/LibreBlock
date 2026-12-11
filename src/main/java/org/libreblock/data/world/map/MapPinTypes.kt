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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.collections.Map

/** `minecraft:map_decoration_type` registry ids in network order. */
enum class MapPinTypes(
    val key: String,
    val asset: String,
    val shownOnFrame: Boolean,
) {
    PLAYER("player", "player", false),
    FRAME("frame", "frame", true),
    RED_MARKER("red_marker", "red_marker", false),
    BLUE_MARKER("blue_marker", "blue_marker", false),
    TARGET_X("target_x", "target_x", true),
    TARGET_POINT("target_point", "target_point", true),
    PLAYER_OFF_MAP("player_off_map", "player_off_map", false),
    PLAYER_OFF_LIMITS("player_off_limits", "player_off_limits", false),
    MANSION("mansion", "woodland_mansion", true),
    MONUMENT("monument", "ocean_monument", true),
    BANNER_WHITE("banner_white", "white_banner", true),
    BANNER_ORANGE("banner_orange", "orange_banner", true),
    BANNER_MAGENTA("banner_magenta", "magenta_banner", true),
    BANNER_LIGHT_BLUE("banner_light_blue", "light_blue_banner", true),
    BANNER_YELLOW("banner_yellow", "yellow_banner", true),
    BANNER_LIME("banner_lime", "lime_banner", true),
    BANNER_PINK("banner_pink", "pink_banner", true),
    BANNER_GRAY("banner_gray", "gray_banner", true),
    BANNER_LIGHT_GRAY("banner_light_gray", "light_gray_banner", true),
    BANNER_CYAN("banner_cyan", "cyan_banner", true),
    BANNER_PURPLE("banner_purple", "purple_banner", true),
    BANNER_BLUE("banner_blue", "blue_banner", true),
    BANNER_BROWN("banner_brown", "brown_banner", true),
    BANNER_GREEN("banner_green", "green_banner", true),
    BANNER_RED("banner_red", "red_banner", true),
    BANNER_BLACK("banner_black", "black_banner", true),
    RED_X("red_x", "red_x", true),
    VILLAGE_DESERT("village_desert", "desert_village", true),
    VILLAGE_PLAINS("village_plains", "plains_village", true),
    VILLAGE_SAVANNA("village_savanna", "savanna_village", true),
    VILLAGE_SNOWY("village_snowy", "snowy_village", true),
    VILLAGE_TAIGA("village_taiga", "taiga_village", true),
    JUNGLE_TEMPLE("jungle_temple", "jungle_temple", true),
    SWAMP_HUT("swamp_hut", "swamp_hut", true),
    TRIAL_CHAMBERS("trial_chambers", "trial_chambers", true),
    ABANDONED_CAMP("abandoned_camp", "abandoned_camp", true),
    ANCIENT_CITY("ancient_city", "ancient_city", true),
    DESERT_PYRAMID("desert_pyramid", "desert_pyramid", true),
    MINESHAFT("mineshaft", "mineshaft", true),
    OCEAN_RUIN_WARM("ocean_ruin_warm", "warm_ocean_ruins", true),
    ;

    val identifier: ResourceLocation = minecraft(key)
    val spriteId: ResourceLocation = minecraft(asset)

    companion object : ValuesEnum<MapPinTypes> {
        override val VALUES: Array<MapPinTypes> = values()
        override val NAME_MAP: Map<String, MapPinTypes> = EnumUtil.getEnumValues(VALUES)
    }
}
