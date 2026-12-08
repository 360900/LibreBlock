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

package org.libreblock.data.registries.item.items.armor.materials

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.items.armor.ArmorItem
import org.libreblock.data.registries.item.items.armor.DefendingArmorItem
import org.libreblock.data.registries.item.items.armor.WearableItem
import org.libreblock.data.registries.item.items.armor.slots.BootsItem
import org.libreblock.data.registries.item.items.armor.slots.ChestplateItem
import org.libreblock.data.registries.item.items.armor.slots.HelmetItem
import org.libreblock.data.registries.item.items.armor.slots.LeggingsItem
import org.libreblock.data.registries.item.items.dye.DyeableItem
import org.libreblock.data.registries.registries.Registries

abstract class LeatherArmor(identifier: ResourceLocation) : ArmorItem(identifier), WearableItem, DefendingArmorItem, DyeableItem {


    open class LeatherBoots(identifier: ResourceLocation = this.identifier) : LeatherArmor(identifier), BootsItem {
        override val defense: Int get() = 1
        override val maxDurability get() = 65

        companion object : ItemFactory<LeatherBoots> {
            override val identifier = minecraft("leather_boots")

            override fun build(registries: Registries, data: JsonObject) = LeatherBoots()
        }
    }

    open class LeatherLeggings(identifier: ResourceLocation = this.identifier) : LeatherArmor(identifier), LeggingsItem {
        override val defense: Int get() = 2
        override val maxDurability get() = 75

        companion object : ItemFactory<LeatherLeggings> {
            override val identifier = minecraft("leather_leggings")

            override fun build(registries: Registries, data: JsonObject) = LeatherLeggings()
        }
    }

    open class LeatherChestplate(identifier: ResourceLocation = this.identifier) : LeatherArmor(identifier), ChestplateItem {
        override val defense: Int get() = 3
        override val maxDurability get() = 80

        companion object : ItemFactory<LeatherChestplate> {
            override val identifier = minecraft("leather_chestplate")

            override fun build(registries: Registries, data: JsonObject) = LeatherChestplate()
        }
    }

    open class LeatherHelmet(identifier: ResourceLocation = this.identifier) : LeatherArmor(identifier), HelmetItem {
        override val defense: Int get() = 1
        override val maxDurability get() = 55

        companion object : ItemFactory<LeatherHelmet> {
            override val identifier = minecraft("leather_helmet")

            override fun build(registries: Registries, data: JsonObject) = LeatherHelmet()
        }
    }
}
