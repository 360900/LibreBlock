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

package org.openblock.recipes.smithing

import org.openblock.data.container.stack.ItemStack
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.openblock.recipes.Ingredient
import org.openblock.recipes.RecipeCategories
import org.openblock.recipes.RecipeFactory

class SmithingTransformRecipe(
    val template: Ingredient,
    override val base: Ingredient,
    override val ingredient: Ingredient,
    override val result: ItemStack?,
) : AbstractSmithingRecipe {
    override val category: RecipeCategories? get() = null

    companion object : RecipeFactory<SmithingTransformRecipe> {
        override val identifier = minecraft("smithing_transform")

        override fun build(buffer: PlayInByteBuffer): SmithingTransformRecipe {
            return SmithingTransformRecipe(
                template = buffer.readIngredient(),
                base = buffer.readIngredient(),
                ingredient = buffer.readIngredient(),
                result = buffer.readItemStack(),
            )
        }
    }
}
