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

package org.libreblock.recipes

import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.recipes.crafting.ShapedRecipe
import org.libreblock.recipes.crafting.ShapelessRecipe
import org.libreblock.recipes.heat.BlastingRecipe
import org.libreblock.recipes.heat.CampfireRecipe
import org.libreblock.recipes.heat.SmeltingRecipe
import org.libreblock.recipes.heat.SmokingRecipe
import org.libreblock.recipes.smithing.SmithingRecipe
import org.libreblock.recipes.smithing.SmithingTransformRecipe
import org.libreblock.recipes.smithing.SmithingTrimRecipe
import org.libreblock.recipes.special.*
import org.libreblock.recipes.special.banner.BannerDuplicateRecipe
import org.libreblock.recipes.special.banner.ShieldDecorationRecipe
import org.libreblock.recipes.special.color.ArmorDyeRecipe
import org.libreblock.recipes.special.color.ShulkerBoxColoringRecipe
import org.libreblock.recipes.special.firework.FireworkRocketRecipe
import org.libreblock.recipes.special.firework.FireworkStarFadeRecipe
import org.libreblock.recipes.special.firework.FireworkStarRecipe
import org.libreblock.recipes.special.map.MapCloningRecipe
import org.libreblock.recipes.special.map.MapExtendingRecipe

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
