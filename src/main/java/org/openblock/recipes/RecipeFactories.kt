/*
 * OpenBlock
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

package org.openblock.recipes

import org.openblock.data.registries.factory.DefaultFactory
import org.openblock.recipes.crafting.ShapedRecipe
import org.openblock.recipes.crafting.ShapelessRecipe
import org.openblock.recipes.heat.BlastingRecipe
import org.openblock.recipes.heat.CampfireRecipe
import org.openblock.recipes.heat.SmeltingRecipe
import org.openblock.recipes.heat.SmokingRecipe
import org.openblock.recipes.smithing.SmithingRecipe
import org.openblock.recipes.smithing.SmithingTransformRecipe
import org.openblock.recipes.smithing.SmithingTrimRecipe
import org.openblock.recipes.special.*
import org.openblock.recipes.special.banner.BannerDuplicateRecipe
import org.openblock.recipes.special.banner.ShieldDecorationRecipe
import org.openblock.recipes.special.color.ArmorDyeRecipe
import org.openblock.recipes.special.color.ShulkerBoxColoringRecipe
import org.openblock.recipes.special.firework.FireworkRocketRecipe
import org.openblock.recipes.special.firework.FireworkStarFadeRecipe
import org.openblock.recipes.special.firework.FireworkStarRecipe
import org.openblock.recipes.special.map.MapCloningRecipe
import org.openblock.recipes.special.map.MapExtendingRecipe

object RecipeFactories : DefaultFactory<RecipeFactory<*>>(
    ShapelessRecipe,
    ShapedRecipe,

    ArmorDyeRecipe,
    BookCloningRecipe,
    MapCloningRecipe,
    MapExtendingRecipe,
    FireworkRocketRecipe,
    FireworkStarRecipe,
    FireworkStarFadeRecipe,
    TippedArrowRecipe,
    BannerDuplicateRecipe,
    ShieldDecorationRecipe,
    ShulkerBoxColoringRecipe,
    SuspiciousStewRecipe,
    RepairItemRecipe,
    DecoratedPotRecipe,

    SmeltingRecipe,
    BlastingRecipe,
    SmokingRecipe,
    CampfireRecipe,

    StoneCuttingRecipe,
    SmithingRecipe, SmithingTransformRecipe, SmithingTrimRecipe,
)
