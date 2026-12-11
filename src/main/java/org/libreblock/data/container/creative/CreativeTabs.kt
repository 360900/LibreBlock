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

package org.libreblock.data.container.creative

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The creative inventory tabs in registry order (ui/creative-inventory rule 3, inventory/containers creative rule 3). */
enum class CreativeTabs(
    val translationKey: String,
    val type: Types,
    val top: Boolean,
    val column: Int,
    icon: String,
    val alignRight: Boolean = false,
) {
    BUILDING_BLOCKS("itemGroup.buildingBlocks", Types.CATEGORY, true, 0, "bricks"),
    COLORED_BLOCKS("itemGroup.coloredBlocks", Types.CATEGORY, true, 1, "cyan_wool"),
    NATURAL_BLOCKS("itemGroup.natural", Types.CATEGORY, true, 2, "grass_block"),
    FUNCTIONAL_BLOCKS("itemGroup.functional", Types.CATEGORY, true, 3, "oak_sign"),
    REDSTONE_BLOCKS("itemGroup.redstone", Types.CATEGORY, true, 4, "redstone"),
    HOTBAR("itemGroup.hotbar", Types.HOTBAR, true, 5, "bookshelf", true),
    SEARCH("itemGroup.search", Types.SEARCH, true, 6, "compass", true),
    TOOLS_AND_UTILITIES("itemGroup.tools", Types.CATEGORY, false, 0, "diamond_pickaxe"),
    COMBAT("itemGroup.combat", Types.CATEGORY, false, 1, "netherite_sword"),
    FOOD_AND_DRINKS("itemGroup.foodAndDrink", Types.CATEGORY, false, 2, "golden_apple"),
    INGREDIENTS("itemGroup.ingredients", Types.CATEGORY, false, 3, "iron_ingot"),
    SPAWN_EGGS("itemGroup.spawnEggs", Types.CATEGORY, false, 4, "creeper_spawn_egg"),
    OP_BLOCKS("itemGroup.op", Types.CATEGORY, false, 5, "command_block", true),
    INVENTORY("itemGroup.inventory", Types.INVENTORY, false, 6, "chest", true),
    ;

    val identifier = minecraft(name.lowercase())
    val icon: ResourceLocation = minecraft(icon)
    val showTitle get() = type != Types.INVENTORY
    val canScroll get() = type != Types.INVENTORY

    enum class Types {
        CATEGORY,
        HOTBAR,
        SEARCH,
        INVENTORY,
    }

    companion object {
        const val TITLE = "container.creative_inventory"
        val DEFAULT = BUILDING_BLOCKS
    }
}
