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
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.factory.ItemFactories
import org.libreblock.data.registries.item.factory.ItemFactory
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.pixlyzer.PixLyzerItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.versions.Version

class ItemRegistry(
    parent: Registry<Item>? = null,
) : Registry<Item>(parent = parent, codec = PixLyzerItem, integrated = ItemFactories) {

    override fun getOrNull(id: Int): Item? {
        if (id == ProtocolDefinition.AIR_ID) return null
        return super.getOrNull(id)
    }

    override fun contains(id: Int) = id == ProtocolDefinition.AIR_ID || super.contains(id)

    /** The entry [id], air included. */
    fun entry(id: Int): Item? = idValueMap[id] ?: parent.let { if (it is ItemRegistry) it.entry(id) else it?.getOrNull(id) }

    override fun deserialize(identifier: ResourceLocation, data: JsonObject, version: Version, registries: Registries?): Item? {
        val item = super.deserialize(identifier, data, version, registries) ?: return null
        item.defaults = data["components"]?.unsafeCast<Map<String, Any?>>() ?: ItemDefaultsTable[identifier]?.components ?: return item
        return item
    }

    operator fun <T : Item> get(factory: ItemFactory<T>): T? {
        val item = this[factory.identifier] ?: return null
        return item.unsafeCast()
    }
}
