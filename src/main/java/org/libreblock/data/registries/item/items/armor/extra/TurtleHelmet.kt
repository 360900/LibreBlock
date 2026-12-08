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

package org.libreblock.data.registries.item.items.armor.extra

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.items.armor.ArmorItem
import org.libreblock.data.registries.item.items.armor.WearableItem
import org.libreblock.data.registries.item.items.armor.slots.HelmetItem
import org.libreblock.data.registries.item.items.weapon.defend.DefendingItem
import org.libreblock.data.registries.registries.Registries

open class TurtleHelmet(identifier: ResourceLocation = this.identifier) : ArmorItem(identifier), WearableItem, DefendingItem, HelmetItem {
    override val defense: Int get() = 2
    override val maxDurability get() = 275

    companion object : ItemFactory<TurtleHelmet> {
        override val identifier = minecraft("turtle_helmet")

        override fun build(registries: Registries, data: JsonObject) = TurtleHelmet()
    }
}
