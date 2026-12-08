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

package org.libreblock.data.registries.enchantment.tool

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.enchantment.Enchantment
import org.libreblock.data.registries.enchantment.slots.SlotSpecificEnchantment
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft

interface ToolEnchantment : SlotSpecificEnchantment {

    object Unbreaking : Enchantment(), ToolEnchantment, Identified {
        override val identifier = minecraft("unbreaking")
    }

    override fun canApply(entity: Entity, slot: EquipmentSlots, item: ItemStack): Boolean {
        return slot == EquipmentSlots.MAIN_HAND
    }
}
