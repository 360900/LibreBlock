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

package org.libreblock.recipes.crafting

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.recipes.Ingredient
import org.libreblock.recipes.RecipeCategories
import org.libreblock.recipes.RecipeFactory
import org.libreblock.util.KUtil.toResourceLocation

class ShapedRecipe(
    val width: Int,
    val height: Int,
    val group: String,
    override val category: RecipeCategories?,
    val ingredients: Array<Ingredient>,
    val result: ItemStack?,
) : CraftingRecipe {


    companion object : RecipeFactory<ShapedRecipe> {
        override val identifier = "crafting_shaped".toResourceLocation()

        override fun build(buffer: PlayInByteBuffer): ShapedRecipe {
            val group = buffer.readString()
            val category = RecipeCategories[buffer.readVarInt()]
            val width = buffer.readVarInt()
            val height = buffer.readVarInt()

            val ingredients = buffer.readArray(width * height) { buffer.readIngredient() }
            val result = buffer.readItemStack()
            buffer.readBoolean()
            return ShapedRecipe(
                width = width,
                height = height,
                group = group,
                category = category,
                ingredients = ingredients,
                result = result
            )
        }
    }
}
