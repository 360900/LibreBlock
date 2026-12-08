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
import org.libreblock.data.registries.registries.Registries

abstract class NetheriteArmor(identifier: ResourceLocation) : ArmorItem(identifier), WearableItem, DefendingArmorItem {


    open class NetheriteBoots(identifier: ResourceLocation = this.identifier) : NetheriteArmor(identifier), BootsItem {
        override val defense: Int get() = 3
        override val maxDurability get() = 481

        companion object : ItemFactory<NetheriteBoots> {
            override val identifier = minecraft("netherite_boots")

            override fun build(registries: Registries, data: JsonObject) = NetheriteBoots()
        }
    }

    open class NetheriteLeggings(identifier: ResourceLocation = this.identifier) : NetheriteArmor(identifier), LeggingsItem {
        override val defense: Int get() = 6
        override val maxDurability get() = 555

        companion object : ItemFactory<NetheriteLeggings> {
            override val identifier = minecraft("netherite_leggings")

            override fun build(registries: Registries, data: JsonObject) = NetheriteLeggings()
        }
    }

    open class NetheriteChestplate(identifier: ResourceLocation = this.identifier) : NetheriteArmor(identifier), ChestplateItem {
        override val defense: Int get() = 8
        override val maxDurability get() = 592

        companion object : ItemFactory<NetheriteChestplate> {
            override val identifier = minecraft("netherite_chestplate")

            override fun build(registries: Registries, data: JsonObject) = NetheriteChestplate()
        }
    }

    open class NetheriteHelmet(identifier: ResourceLocation = this.identifier) : NetheriteArmor(identifier), HelmetItem {
        override val defense: Int get() = 3
        override val maxDurability get() = 407

        companion object : ItemFactory<NetheriteHelmet> {
            override val identifier = minecraft("netherite_helmet")

            override fun build(registries: Registries, data: JsonObject) = NetheriteHelmet()
        }
    }
}
