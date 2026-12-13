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

package org.libreblock.data.container.stack

import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.ConcurrentHashMap

/**
 * The item's default component map used to normalize received patches (spec `data/item-defaults` statement 2): its data form
 * ([Item.defaults], from [ItemDefaultsTable]) bound to network values against the registries, built once per registry revision.
 * Item-specific defaults can be registered, which replace those components of the item's map.
 */
object ItemDefaults {
    private val overrides = mutableMapOf<ResourceLocation, Map<ResourceLocation, Any?>>()
    private val builtin = Bound(0)

    fun register(item: ResourceLocation, defaults: Map<ResourceLocation, Any?>) {
        overrides[item] = defaults
    }

    /** The bound defaults of [item]; without [registries] ids resolve in the built-in tables. */
    fun of(item: Item, registries: Registries?): Map<ResourceLocation, Any?> {
        val defaults = cache(registries).items.getOrPut(item.identifier) { build(item.identifier, item.defaults, registries) }
        return overrides[item.identifier]?.let { defaults + it } ?: defaults
    }

    /** The bound defaults the table lists for [item], for an item whose registry has none; empty without the table. */
    fun table(item: ResourceLocation, registries: Registries?): Map<ResourceLocation, Any?> {
        if (!IntegratedAssets.DEFAULT.loaded) return emptyMap()
        return cache(registries).table.getOrPut(item) { build(item, ItemDefaultsTable[item]?.components ?: emptyMap(), registries) }
    }

    private fun cache(registries: Registries?): Bound {
        if (registries == null) return builtin
        registries.itemDefaults?.takeIf { it.revision == registries.revision }?.let { return it }
        return Bound(registries.revision).also { registries.itemDefaults = it }
    }

    /** The defaults bound at [revision], by item id, never by item: an item reaches its session's registries, so a cache keyed by items kept every ended session's registries alive. */
    class Bound(val revision: Int) {
        val items = ConcurrentHashMap<ResourceLocation, Map<ResourceLocation, Any?>>()
        val table = ConcurrentHashMap<ResourceLocation, Map<ResourceLocation, Any?>>()
    }

    /** Binds every default of [item]; a component that does not bind is left out. */
    fun build(item: Item, registries: Registries?) = build(item.identifier, item.defaults, registries)

    private fun build(item: ResourceLocation, defaults: Map<String, Any?>, registries: Registries?): Map<ResourceLocation, Any?> {
        val reader = DefaultComponentReader(registries)
        val result = LinkedHashMap<ResourceLocation, Any?>()
        for ((type, value) in defaults) {
            try {
                result[ResourceLocation.of(type)] = reader.read(type, value)
            } catch (error: RuntimeException) {
                Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Default $type of $item does not bind: ${error.message}" }
            }
        }
        return result
    }

    /** The registered item-specific defaults of [item], or null. */
    fun specific(item: ResourceLocation): Map<ResourceLocation, Any?>? = overrides[item]

    /** Every registered item-specific default map. */
    fun specific(): Collection<Map<ResourceLocation, Any?>> = overrides.values

    /** The common map of every item (statement 3), bound to [registries]. */
    fun common(registries: Registries): Map<ResourceLocation, Any?> {
        val reader = DefaultComponentReader(registries)
        return ItemDefaultsTable.common.entries.associateTo(LinkedHashMap()) { (type, value) -> ResourceLocation.of(type) to reader.read(type, value) }
    }

    /** Structural equality, field by field, with the spec's NaN and potion effect rules. */
    fun equals(value: Any?, default: Any?): Boolean {
        if (value is Float && default is Float) return value.toRawBits() == default.toRawBits() || (value.isNaN() && default.isNaN())
        if (value is Double && default is Double) return value.toRawBits() == default.toRawBits() || (value.isNaN() && default.isNaN())
        if (value is Codecs.IdSet && default is Codecs.IdSet) return value == default
        if (value is List<*> && default is List<*>) {
            if (value.size != default.size) return false
            return value.indices.all { equals(value[it], default[it]) }
        }
        if (value is Map<*, *> && default is Map<*, *>) {
            val effect = value["amplifier"] != null && value["duration"] != null
            val valueKeys = value.keys.map { it.toString() }.filter { !(effect && it == "hidden_effect") }
            val defaultKeys = default.keys.map { it.toString() }.filter { !(effect && it == "hidden_effect") }
            if (valueKeys.toSet() != defaultKeys.toSet()) return false
            return valueKeys.all { key -> equals(value[key], default[key]) }
        }
        return value == default
    }
}
