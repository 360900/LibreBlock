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

abstract class ChainmailArmor(identifier: ResourceLocation) : ArmorItem(identifier), WearableItem, DefendingArmorItem {


    open class ChainmailBoots(identifier: ResourceLocation = this.identifier) : ChainmailArmor(identifier), BootsItem {
        override val defense: Int get() = 1
        override val maxDurability get() = 195

        companion object : ItemFactory<ChainmailBoots> {
            override val identifier = minecraft("chainmail_boots")

            override fun build(registries: Registries, data: JsonObject) = ChainmailBoots()
        }
    }

    open class ChainmailLeggings(identifier: ResourceLocation = this.identifier) : ChainmailArmor(identifier), LeggingsItem {
        override val defense: Int get() = 4
        override val maxDurability get() = 225

        companion object : ItemFactory<ChainmailLeggings> {
            override val identifier = minecraft("chainmail_leggings")

            override fun build(registries: Registries, data: JsonObject) = ChainmailLeggings()
        }
    }

    open class ChainmailChestplate(identifier: ResourceLocation = this.identifier) : ChainmailArmor(identifier), ChestplateItem {
        override val defense: Int get() = 5
        override val maxDurability get() = 240

        companion object : ItemFactory<ChainmailChestplate> {
            override val identifier = minecraft("chainmail_chestplate")

            override fun build(registries: Registries, data: JsonObject) = ChainmailChestplate()
        }
    }

    open class ChainmailHelmet(identifier: ResourceLocation = this.identifier) : ChainmailArmor(identifier), HelmetItem {
        override val defense: Int get() = 2
        override val maxDurability get() = 165

        companion object : ItemFactory<ChainmailHelmet> {
            override val identifier = minecraft("chainmail_helmet")

            override fun build(registries: Registries, data: JsonObject) = ChainmailHelmet()
        }
    }
}
