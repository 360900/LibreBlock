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

package org.libreblock.recipes.heat

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.recipes.Ingredient
import org.libreblock.recipes.RecipeCategories
import org.libreblock.recipes.RecipeFactory

interface HeatRecipeFactory<T : HeatRecipe> : RecipeFactory<HeatRecipe> {

    fun build(group: String, category: RecipeCategories?, ingredient: Ingredient, result: ItemStack?, experience: Float, cookingTime: Int): T

    override fun build(buffer: PlayInByteBuffer): T {
        return build(
            group = buffer.readString(),
            category = if (buffer.versionId >= ProtocolVersions.V_22W42A) RecipeCategories[buffer.readVarInt()] else null,
            ingredient = buffer.readIngredient(),
            result = buffer.readItemStack(),
            experience = buffer.readFloat(),
            cookingTime = buffer.readVarInt(),
        )
    }
}
