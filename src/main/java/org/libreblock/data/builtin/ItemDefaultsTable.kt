/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.builtin

import org.libreblock.data.Rarities
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The 26.4 item registry and each item's default data components in their data form (spec `data/item-defaults`), from LibreBlock's own table. */
object ItemDefaultsTable {
    const val ITEMS = 1686
    const val COOKING_FUEL = "minecraft:cooking_fuel"

    /** [components]: the common map with the item's additions and overrides, then `item_name` and `item_model` (statements 3 to 5). */
    class Item(val id: Int, val identifier: ResourceLocation, val translationKey: String, val components: Map<String, Any?>)

    /** Common default component map of every item (statement 3). */
    val common: Map<String, Any?>

    /** Cooking time provider key to its normal and fast ticks (statement 20). */
    val cookingTimes: Map<String, List<Int>>
    val items: List<Item>
    private val identifiers: Map<ResourceLocation, Item>

    init {
        val data: Map<String, Any> = BuiltinData.read("item_defaults")
        @Suppress("UNCHECKED_CAST")
        common = data["common"] as Map<String, Any?>
        @Suppress("UNCHECKED_CAST")
        cookingTimes = data["cooking_times"] as Map<String, List<Int>>
        @Suppress("UNCHECKED_CAST")
        val values = data["values"] as List<List<Any?>>
        @Suppress("UNCHECKED_CAST")
        items = (data["items"] as List<List<Any>>).mapIndexed { id, entry ->
            val identifier = minecraft(entry[0] as String)
            val key = "${if (entry[1] == "b") "block" else "item"}.minecraft.${identifier.path.replace('/', '.')}"
            val components = LinkedHashMap(common)
            for (index in entry.getOrNull(2) as List<Int>? ?: emptyList()) values[index].let { (type, value) -> components[type as String] = value }
            components["minecraft:item_name"] = mapOf("translate" to key)
            components["minecraft:item_model"] = identifier.toString()
            Item(id, identifier, key, components)
        }
        identifiers = items.associateBy { it.identifier }
    }

    operator fun get(id: Int): Item? = items.getOrNull(id)

    operator fun get(identifier: ResourceLocation): Item? = identifiers[identifier]

    /** Normal burn time in ticks of an item's `minecraft:cooking_fuel`, null without one. */
    fun fuelTime(item: Item): Int? = (item.components[COOKING_FUEL] as Map<*, *>?)?.let { cookingTimes[it["burn_time"]]?.first() }

    /** The registry entries in the format [org.libreblock.data.registries.registries.Registries.load] reads. */
    fun entries(): Map<String, Map<String, Any>> = items.associate { item ->
        val components = item.components
        item.identifier.toString() to mapOf(
            "id" to item.id,
            "rarity" to Rarities.valueOf((components["minecraft:rarity"] as String).uppercase()).ordinal,
            "max_stack_size" to (components["minecraft:max_stack_size"] as Number).toInt(),
            "max_damage" to ((components["minecraft:max_damage"] as Number?)?.toInt() ?: 0),
            "components" to components,
            "translation_key" to item.translationKey,
        )
    }
}
