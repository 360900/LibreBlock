/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.recipes.book

/** Recipe book categories in registry id order (spec ui/recipe-book, Data and identifiers). */
enum class RecipeBookCategories(vararg val icons: String) {
    CRAFTING_BUILDING_BLOCKS("bricks"),
    CRAFTING_REDSTONE("redstone"),
    CRAFTING_EQUIPMENT("iron_axe", "golden_sword"),
    CRAFTING_MISC("lava_bucket", "apple"),
    FURNACE_FOOD("porkchop"),
    FURNACE_BLOCKS("stone"),
    FURNACE_MISC("lava_bucket", "emerald"),
    BLAST_FURNACE_BLOCKS("redstone_ore"),
    BLAST_FURNACE_MISC("iron_shovel", "golden_leggings"),
    SMOKER_FOOD("porkchop"),
    STONECUTTER,
    SMITHING,
    CAMPFIRE,
    ;

    val path = name.lowercase()
    val translationKey = "recipe_book_category.minecraft.$path"

    companion object {
        val VALUES = entries.toTypedArray()

        operator fun get(id: Int) = VALUES.getOrNull(id)
    }
}

/** Book types with their tab categories, top to bottom after the all tab (rules 10 and 12). */
enum class RecipeBookTypes(vararg val categories: RecipeBookCategories) {
    CRAFTING(RecipeBookCategories.CRAFTING_EQUIPMENT, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, RecipeBookCategories.CRAFTING_MISC, RecipeBookCategories.CRAFTING_REDSTONE),
    FURNACE(RecipeBookCategories.FURNACE_FOOD, RecipeBookCategories.FURNACE_BLOCKS, RecipeBookCategories.FURNACE_MISC),
    BLAST_FURNACE(RecipeBookCategories.BLAST_FURNACE_BLOCKS, RecipeBookCategories.BLAST_FURNACE_MISC),
    SMOKER(RecipeBookCategories.SMOKER_FOOD),
    ;

    /** Shown tabs: null is the all tab. */
    val tabs: List<RecipeBookCategories?> = listOf(null) + categories

    val furnace get() = this != CRAFTING
}
