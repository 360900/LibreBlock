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

package org.libreblock.data.registries.item

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.item.factory.ItemFactories
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.pixlyzer.PixLyzerItem
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.protocol.protocol.ProtocolDefinition

class ItemRegistry(
    parent: Registry<Item>? = null,
) : Registry<Item>(parent = parent, codec = PixLyzerItem, integrated = ItemFactories) {

    override fun getOrNull(id: Int): Item? {
        if (id == ProtocolDefinition.AIR_ID) return null
        return super.getOrNull(id)
    }

    operator fun <T : Item> get(factory: ItemFactory<T>): T? {
        val item = this[factory.identifier] ?: return null
        return item.unsafeCast()
    }
}
