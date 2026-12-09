/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation

/** `Recipe Display`. */
fun PlayInByteBuffer.readRecipeDisplay(): RecipeDisplay {
    val type = session.registries.recipeDisplay[readVarInt()]
    return when (type.path) {
        "crafting_shapeless" -> ShapelessRecipeDisplay(
            ingredients = readArray(readVarInt()) { readSlotDisplay() }.toList(),
            result = readSlotDisplay(),
            craftingStation = readSlotDisplay(),
        )

        "crafting_shaped" -> ShapedRecipeDisplay(
            width = readVarInt(),
            height = readVarInt(),
            ingredients = readArray(readVarInt()) { readSlotDisplay() }.toList(),
            result = readSlotDisplay(),
            craftingStation = readSlotDisplay(),
        )

        "furnace" -> FurnaceRecipeDisplay(
            ingredient = readSlotDisplay(),
            fuel = readSlotDisplay(),
            result = readSlotDisplay(),
            craftingStation = readSlotDisplay(),
            cookingTime = readVarInt(),
            experience = readFloat(),
        )

        "stonecutter" -> StonecutterRecipeDisplay(
            ingredient = readSlotDisplay(),
            result = readSlotDisplay(),
            craftingStation = readSlotDisplay(),
        )

        "smithing" -> SmithingRecipeDisplay(
            template = readSlotDisplay(),
            base = readSlotDisplay(),
            addition = readSlotDisplay(),
            result = readSlotDisplay(),
            craftingStation = readSlotDisplay(),
        )

        else -> throw IllegalArgumentException("Unknown recipe display type $type")
    }
}

/** `Slot Display`. */
fun PlayInByteBuffer.readSlotDisplay(): SlotDisplay {
    val type = session.registries.slotDisplay[readVarInt()]
    return when (type.path) {
        "empty" -> EmptySlotDisplay
        "any_fuel" -> AnyFuelSlotDisplay
        "with_any_potion" -> WithAnyPotionSlotDisplay(readSlotDisplay())
        "only_with_component" -> OnlyWithComponentSlotDisplay(readSlotDisplay(), readVarInt())
        "item" -> ItemSlotDisplay(readVarInt())
        "item_stack" -> ItemStackSlotDisplay(readItemStack())
        "tag" -> TagSlotDisplay(readResourceLocation())
        "dyed" -> DyedSlotDisplay(readSlotDisplay(), readSlotDisplay())
        "smithing_trim" -> SmithingTrimSlotDisplay(readSlotDisplay(), readSlotDisplay(), readVarInt())
        "with_remainder" -> WithRemainderSlotDisplay(readSlotDisplay(), readSlotDisplay())
        "composite" -> CompositeSlotDisplay(readArray(readVarInt()) { readSlotDisplay() }.toList())
        else -> throw IllegalArgumentException("Unknown slot display type $type")
    }
}

sealed interface RecipeDisplay

data class ShapelessRecipeDisplay(val ingredients: List<SlotDisplay>, val result: SlotDisplay, val craftingStation: SlotDisplay) : RecipeDisplay
data class ShapedRecipeDisplay(val width: Int, val height: Int, val ingredients: List<SlotDisplay>, val result: SlotDisplay, val craftingStation: SlotDisplay) : RecipeDisplay
data class FurnaceRecipeDisplay(val ingredient: SlotDisplay, val fuel: SlotDisplay, val result: SlotDisplay, val craftingStation: SlotDisplay, val cookingTime: Int, val experience: Float) : RecipeDisplay
data class StonecutterRecipeDisplay(val ingredient: SlotDisplay, val result: SlotDisplay, val craftingStation: SlotDisplay) : RecipeDisplay
data class SmithingRecipeDisplay(val template: SlotDisplay, val base: SlotDisplay, val addition: SlotDisplay, val result: SlotDisplay, val craftingStation: SlotDisplay) : RecipeDisplay

sealed interface SlotDisplay

object EmptySlotDisplay : SlotDisplay
object AnyFuelSlotDisplay : SlotDisplay
data class WithAnyPotionSlotDisplay(val base: SlotDisplay) : SlotDisplay
data class OnlyWithComponentSlotDisplay(val base: SlotDisplay, val componentType: Int) : SlotDisplay
data class ItemSlotDisplay(val item: Int) : SlotDisplay
data class ItemStackSlotDisplay(val stack: ItemStack?) : SlotDisplay
data class TagSlotDisplay(val tag: ResourceLocation) : SlotDisplay
data class DyedSlotDisplay(val dye: SlotDisplay, val target: SlotDisplay) : SlotDisplay
data class SmithingTrimSlotDisplay(val base: SlotDisplay, val material: SlotDisplay, val pattern: Int) : SlotDisplay
data class WithRemainderSlotDisplay(val ingredient: SlotDisplay, val remainder: SlotDisplay) : SlotDisplay
data class CompositeSlotDisplay(val options: List<SlotDisplay>) : SlotDisplay
