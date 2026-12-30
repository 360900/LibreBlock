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
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.tags.TagManager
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

    /** Registers [defaults] for [item]; they are checked on their own here and merged with the item's own defaults where [of] merges them. */
    fun register(item: ResourceLocation, defaults: Map<ResourceLocation, Any?>) {
        validate(defaults, item)
        overrides[item] = defaults
    }

    /** Drops the item-specific defaults [register] added for [item]. */
    fun unregister(item: ResourceLocation) {
        overrides -= item
    }

    /** The bound defaults of [item] with its registered item-specific defaults; without [registries] ids resolve in the built-in tables. */
    fun of(item: Item, registries: Registries?): Map<ResourceLocation, Any?> {
        val bound = cache(registries)
        val defaults = bound.items.getOrPut(item.identifier) { resolve(item.identifier, item.defaults, registries, bound.tags) }.values
        val override = overrides[item.identifier] ?: return defaults
        return (defaults + override).also { validate(it, item.identifier) }
    }

    /** The bound defaults the table lists for [item], for an item whose registry has none; empty without the table. */
    fun table(item: ResourceLocation, registries: Registries?): Map<ResourceLocation, Any?> {
        if (!IntegratedAssets.DEFAULT.loaded) return emptyMap()
        val bound = cache(registries)
        return bound.table.getOrPut(item) { resolve(item, ItemDefaultsTable[item]?.components ?: emptyMap(), registries, bound.tags) }.values
    }

    private fun cache(registries: Registries?): Bound {
        if (registries == null) return builtin
        registries.itemDefaults?.takeIf { it.revision == registries.revision }?.let { return it }
        return Bound(registries.revision).also { registries.itemDefaults = it }
    }

    /** Binds and checks the defaults; for a tag-only update, reuses the ones whose references did not change. */
    fun bind(registries: Registries, tags: TagManager, tagsOnly: Boolean = false) {
        val previous = registries.itemDefaults?.takeIf { tagsOnly && it.revision == registries.revision && it.tags != null }
        val bound = Bound(registries.revision, tags)
        for (item in registries.item) {
            val defaults = previous?.items?.get(item.identifier)?.takeIf { it.reusable(item.defaults, previous.tags, tags) }
                ?: resolve(item.identifier, item.defaults, registries, tags)
            validate(overrides[item.identifier]?.let { defaults.values + it } ?: defaults.values, item.identifier)
            bound.items[item.identifier] = defaults
            if (ItemDefaultsTable[item.identifier]?.components === item.defaults) bound.table[item.identifier] = defaults
        }
        for (entry in ItemDefaultsTable.items) {
            if (bound.table.containsKey(entry.identifier)) continue // the same map, bound with its item
            val defaults = previous?.table?.get(entry.identifier)?.takeIf { it.reusable(entry.components, previous.tags, tags) }
                ?: resolve(entry.identifier, entry.components, registries, tags)
            validate(defaults.values, entry.identifier)
            bound.table[entry.identifier] = defaults
        }
        registries.itemDefaults = bound
    }

    /** The defaults bound at [revision], by item id, never by item: an item reaches its session's registries, so a cache keyed by items kept every ended session's registries alive. */
    class Bound(val revision: Int, val tags: TagManager? = null) {
        internal val items = ConcurrentHashMap<ResourceLocation, Defaults>()
        internal val table = ConcurrentHashMap<ResourceLocation, Defaults>()
    }

    internal class Defaults(
        private val source: Map<String, Any?>,
        val values: Map<ResourceLocation, Any?>,
        private val references: Set<Pair<ResourceLocation, ResourceLocation>>,
    ) {
        fun reusable(source: Map<String, Any?>, before: TagManager?, after: TagManager) =
            this.source === source && references.all { (type, name) -> before?.tag(type, name) === after.tag(type, name) }
    }

    private fun cachedTags(registries: Registries?): TagManager? = registries?.itemDefaults?.takeIf { it.revision == registries.revision }?.tags

    /** Binds every default of [item]; a component that does not bind is left out. */
    fun build(item: Item, registries: Registries?): Map<ResourceLocation, Any?> {
        val defaults = build(item.identifier, item.defaults, DefaultComponentReader(registries, cachedTags(registries)))
        validate(defaults, item.identifier)
        return defaults
    }

    private fun resolve(item: ResourceLocation, defaults: Map<String, Any?>, registries: Registries?, tags: TagManager?): Defaults {
        var references: MutableSet<Pair<ResourceLocation, ResourceLocation>>? = null
        val reader = DefaultComponentReader(registries, tags)
        reader.onTag = { type, name ->
            val set = references ?: HashSet<Pair<ResourceLocation, ResourceLocation>>().also { references = it }
            set += type to name
        }
        return Defaults(defaults, build(item, defaults, reader), references.orEmpty())
    }

    private fun build(item: ResourceLocation, defaults: Map<String, Any?>, reader: DefaultComponentReader): Map<ResourceLocation, Any?> {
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

    private val DAMAGE = ResourceLocation.of("minecraft:damage")
    private val MAX_STACK_SIZE = ResourceLocation.of("minecraft:max_stack_size")

    private fun validate(components: Map<*, *>, item: Any?) {
        if (!components.containsKey(DAMAGE)) return
        val stack = (components[MAX_STACK_SIZE] as? Number)?.toInt() ?: return
        require(stack <= 1) { "Invalid default components for $item: damage with max_stack_size $stack" }
    }

    /** The registered item-specific defaults of [item], or null. */
    fun specific(item: ResourceLocation): Map<ResourceLocation, Any?>? = overrides[item]

    /** Every registered item-specific default map. */
    fun specific(): Collection<Map<ResourceLocation, Any?>> = overrides.values

    /** The common map of every item (statement 3), bound to [registries]. */
    fun common(registries: Registries): Map<ResourceLocation, Any?> {
        val reader = DefaultComponentReader(registries, cachedTags(registries))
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
            val valueMap = normalizeSignText(value) ?: value
            val defaultMap = normalizeSignText(default) ?: default
            val effect = valueMap["amplifier"] != null && valueMap["duration"] != null
            val valueEntries = valueMap.entries.filter { !(effect && it.key == "hidden_effect") }
            val defaultEntries = defaultMap.entries.filter { !(effect && it.key == "hidden_effect") }
            if (valueEntries.size != defaultEntries.size) return false
            val remaining = defaultEntries.toMutableList()
            for ((key, child) in valueEntries) {
                val index = remaining.indexOfFirst { equals(key, it.key) }
                if (index < 0) return false
                val entry = remaining.removeAt(index)
                if (!equals(child, entry.value)) return false
            }
            return true
        }
        return value == default
    }

    private fun normalizeSignText(map: Map<*, *>): Map<*, *>? {
        val messages = map["messages"] as? List<*> ?: return null
        if ("filtered_messages" !in map) return null
        val normalizedMessages = messages.map { TextDataForm.of(it) }
        val filtered = (map["filtered_messages"] as? List<*>)?.map { TextDataForm.of(it) }?.takeIf { it != normalizedMessages }
        if (filtered != null) return null
        return map - "filtered_messages"
    }
}
