/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

package org.libreblock.data.container.types

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.container.Container
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.via.ViaTranslation

/** furnace, blast_furnace and smoker: ingredient, fuel, result and four data slots (Menu layouts, Animated widgets). */
class FurnaceMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int, val kind: Kind) : Container(session, type, title, id, 4) {
    init {
        own(0, 56, 17, SlotSection.INPUT).narrationName = "narration.slot.name.ingredient"
        add(FuelSlot(this)).narrationName = "narration.slot.name.fuel"
        result(2, 116, 35, whole = false).narrationName = "narration.slot.name.result"
        playerBlock(8, 84)
    }

    private fun input(stack: ItemStack) = ItemRules.inPropertySet(session, kind.input, stack)

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 2 -> move(index, 3, 39, true)
            index == 0 || index == 1 -> move(index, 3, 39, false)
            input(stack) -> move(index, 0, 1, false)
            ItemRules.cookingFuel(session, stack) -> move(index, 1, 2, false)
            index in 3 until 30 -> move(index, 30, 39, false)
            else -> move(index, 3, 30, false)
        }
    }

    /** The fuel slot: a cooking fuel, or a bucket limited to one. */
    class FuelSlot(private val menu: Container) : MenuSlot(menu.items, 1, 56, 53, SlotSection.FUEL) {
        override fun mayPlace(stack: ItemStack) = ItemRules.cookingFuel(menu.session, stack) || ItemRules.isItem(stack, ItemRules.BUCKET)
        override fun maxStackSize(stack: ItemStack, most: Int) = if (ItemRules.isItem(stack, ItemRules.BUCKET)) 1 else super.maxStackSize(stack, most)
    }

    enum class Kind(id: String, val book: Int) {
        FURNACE("furnace", 1),
        BLAST_FURNACE("blast_furnace", 2),
        SMOKER("smoker", 3),
        ;

        val sprites = id
        val input = minecraft("${id}_input")
    }
}

/** brewing_stand: three bottles, the ingredient, the fuel and four data slots. */
class BrewingStandMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 4) {
    init {
        for ((index, position) in BOTTLES.withIndex()) own(index, position.first, position.second, SlotSection.RESULT, "container/slot/potion", 1) { ItemRules.potionInput(session, it) }.narrationName = "narration.slot.name.potion"
        own(3, 79, 17, SlotSection.INPUT) { ingredient(it) }.narrationName = "narration.slot.name.ingredient"
        own(4, 17, 17, SlotSection.FUEL, "container/slot/brewing_fuel") { ItemRules.brewingFuel(session, it) }.narrationName = "narration.slot.name.fuel"
        playerBlock(8, 84)
    }

    private fun ingredient(stack: ItemStack) = ItemRules.inPropertySet(session, REAGENT, stack)

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        if (index in 0..4) return move(index, 5, 41, true)
        if (ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) return oldQuickMove(index, stack)
        return when {
            ItemRules.brewingFuel(session, stack) -> {
                if (move(index, 4, 5, false) != null) return null
                if (!ingredient(stack)) return null
                move(index, 3, 4, false)
            }

            ingredient(stack) -> move(index, 3, 4, false)
            ItemRules.potionInput(session, stack) -> move(index, 0, 3, false)
            index in 5 until 32 -> move(index, 32, 41, false)
            index in 32 until 41 -> move(index, 5, 32, false)
            else -> move(index, 5, 41, false)
        }
    }

    /** Servers before 1.17 do not correct a wrong prediction: single bottles only, and before 1.15 no way into the fuel slot. */
    private fun oldQuickMove(index: Int, stack: ItemStack): ItemStack? = when {
        !ViaTranslation.older(session.connection, ProtocolVersion.v1_15) && ItemRules.brewingFuel(session, stack) -> move(index, 4, 5, false) ?: if (ingredient(stack)) move(index, 3, 4, false) else null
        ingredient(stack) -> move(index, 3, 4, false)
        stack.count == 1 && ItemRules.potionInput(session, stack) -> move(index, 0, 3, false)
        index < 32 -> move(index, 32, 41, false)
        else -> move(index, 5, 32, false)
    }

    companion object {
        val BOTTLES = listOf(56 to 51, 79 to 58, 102 to 51)
        val REAGENT = minecraft("brewing_reagent")
    }
}
