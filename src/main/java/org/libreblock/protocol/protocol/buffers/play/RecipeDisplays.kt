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
package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderId
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderOr
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.Codecs.IdSet

/** `Recipe Display`. */
fun PlayInByteBuffer.readRecipeDisplay(): RecipeDisplay {
    val type = session.registries.recipeDisplay[readVarInt()]
    return when (type.path) {
        "crafting_shapeless" -> ShapelessRecipeDisplay(
            ingredients = readArray { readSlotDisplay() }.toList(),
            result = readSlotDisplay(),
            craftingStation = readSlotDisplay(),
        )

        "crafting_shaped" -> {
            val width = readVarInt()
            val height = readVarInt()
            val ingredients = readArray { readSlotDisplay() }.toList()
            check(ingredients.size == width * height) { "Shaped recipe display with ${ingredients.size} ingredients for ${width}x$height" }
            ShapedRecipeDisplay(
                width = width,
                height = height,
                ingredients = ingredients,
                result = readSlotDisplay(),
                craftingStation = readSlotDisplay(),
            )
        }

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
        "only_with_component" -> OnlyWithComponentSlotDisplay(readSlotDisplay(), readHolderId(BuiltinRegistries["data_component_type"].registry!!))
        "item" -> ItemSlotDisplay(readHolderId(session.registries.item))
        "item_stack" -> ItemStackSlotDisplay(readItemStackTemplate())
        "tag" -> TagSlotDisplay(readItemIdSet(allowEmpty = true))
        "dyed" -> DyedSlotDisplay(readSlotDisplay(), readSlotDisplay())
        "smithing_trim" -> SmithingTrimSlotDisplay(readSlotDisplay(), readSlotDisplay(), readTrimPattern())
        "with_remainder" -> WithRemainderSlotDisplay(readSlotDisplay(), readSlotDisplay())
        "composite" -> CompositeSlotDisplay(readArray { readSlotDisplay() }.toList())
        else -> throw IllegalArgumentException("Unknown slot display type $type")
    }
}

private fun PlayInByteBuffer.readTrimPattern(): Codecs.IdOr<*> {
    val pattern = readHolderOr(null) { TRIM_PATTERN.read(this) }
    require(pattern.id < (session.registries.synced[TRIM_PATTERNS]?.size ?: 0)) { "Trim pattern ${pattern.id} out of range" }
    return pattern
}

private val TRIM_PATTERNS = minecraft("trim_pattern")

private val TRIM_PATTERN = Codecs.record(
    "asset_name" to Codecs.IDENTIFIER,
    "description" to Codecs.TEXT_WITH_QUOTA,
    "decal" to Codecs.BOOLEAN,
)

sealed interface RecipeDisplay {
    val result: SlotDisplay
    val craftingStation: SlotDisplay
}

data class ShapelessRecipeDisplay(val ingredients: List<SlotDisplay>, override val result: SlotDisplay, override val craftingStation: SlotDisplay) : RecipeDisplay
data class ShapedRecipeDisplay(val width: Int, val height: Int, val ingredients: List<SlotDisplay>, override val result: SlotDisplay, override val craftingStation: SlotDisplay) : RecipeDisplay
data class FurnaceRecipeDisplay(val ingredient: SlotDisplay, val fuel: SlotDisplay, override val result: SlotDisplay, override val craftingStation: SlotDisplay, val cookingTime: Int, val experience: Float) : RecipeDisplay
data class StonecutterRecipeDisplay(val ingredient: SlotDisplay, override val result: SlotDisplay, override val craftingStation: SlotDisplay) : RecipeDisplay
data class SmithingRecipeDisplay(val template: SlotDisplay, val base: SlotDisplay, val addition: SlotDisplay, override val result: SlotDisplay, override val craftingStation: SlotDisplay) : RecipeDisplay

sealed interface SlotDisplay

object EmptySlotDisplay : SlotDisplay
object AnyFuelSlotDisplay : SlotDisplay
data class WithAnyPotionSlotDisplay(val base: SlotDisplay) : SlotDisplay
data class OnlyWithComponentSlotDisplay(val base: SlotDisplay, val componentType: Int) : SlotDisplay
data class ItemSlotDisplay(val item: Int) : SlotDisplay
data class ItemStackSlotDisplay(val stack: ItemStackTemplate) : SlotDisplay
data class TagSlotDisplay(val tag: IdSet) : SlotDisplay
data class DyedSlotDisplay(val dye: SlotDisplay, val target: SlotDisplay) : SlotDisplay
data class SmithingTrimSlotDisplay(val base: SlotDisplay, val material: SlotDisplay, val pattern: Codecs.IdOr<*>) : SlotDisplay {
    val seed: Long = java.util.concurrent.ThreadLocalRandom.current().nextLong()
}
data class WithRemainderSlotDisplay(val ingredient: SlotDisplay, val remainder: SlotDisplay) : SlotDisplay
data class CompositeSlotDisplay(val options: List<SlotDisplay>) : SlotDisplay
