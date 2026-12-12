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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The 26.4 block registry and global block state ids (spec `data/block-states`), from LibreBlock's own table. */
object BlockStateTable {
    const val BLOCKS = 1311
    const val STATES = 37840

    /** [values] in declared order: index 0 first. */
    class Property(val name: String, val domain: String, val values: List<String>) {
        val size get() = values.size

        fun index(value: String) = values.indexOf(value)
    }

    /** [properties] sorted by name: the first varies slowest. [default] is the local offset of the default state. */
    class Schema(val name: String, val properties: List<Property>, val default: Int) {
        val count = properties.fold(1) { count, property -> count * property.size }
        private val strides = IntArray(properties.size).also { for (index in properties.indices.reversed()) it[index] = if (index == properties.lastIndex) 1 else properties[index + 1].size * it[index + 1] }

        fun stride(index: Int) = strides[index]

        /** The local offset of these values; a property they lack keeps value index 0. `-1` if a value is invalid. */
        fun offset(values: Map<String, String>): Int {
            var offset = 0
            for ((index, property) in properties.withIndex()) {
                val value = values[property.name]?.let { property.index(it) } ?: 0
                if (value < 0) return -1
                offset += value * strides[index]
            }
            return offset
        }

        /** Property name to value, in name order. */
        fun values(offset: Int): Map<String, String> = properties.withIndex().associate { (index, property) -> property.name to property.values[offset / strides[index] % property.size] }
    }

    class Block(val id: Int, val identifier: ResourceLocation, val schema: Schema, val base: Int) {
        val count get() = schema.count
        val default get() = base + schema.default
        val states get() = base until base + count

        fun state(values: Map<String, String>) = schema.offset(values).let { if (it < 0) -1 else base + it }
    }

    val domains: Map<String, List<String>>
    val schemas: Map<String, Schema>
    val blocks: List<Block>
    private val identifiers: Map<ResourceLocation, Block>
    private val bases: IntArray

    init {
        val data: Map<String, Any> = BuiltinData.read("block_states")
        @Suppress("UNCHECKED_CAST")
        domains = data["domains"] as Map<String, List<String>>
        @Suppress("UNCHECKED_CAST")
        schemas = (data["schemas"] as Map<String, Map<String, Any>>).mapValues { (name, schema) ->
            val properties = (schema["properties"] as Map<String, String>).entries.sortedBy { it.key }.map { (property, domain) -> Property(property, domain, domains[domain]!!) }
            Schema(name, properties, (schema["default"] as Number).toInt())
        }
        var base = 0
        @Suppress("UNCHECKED_CAST")
        blocks = (data["blocks"] as List<List<String>>).mapIndexed { id, (block, schema) -> Block(id, minecraft(block), schemas[schema]!!, base).also { base += it.count } }
        identifiers = blocks.associateBy { it.identifier }
        bases = IntArray(blocks.size) { blocks[it].base }
    }

    val states: Int get() = blocks.last().let { it.base + it.count }

    operator fun get(id: Int): Block? = blocks.getOrNull(id)

    operator fun get(identifier: ResourceLocation): Block? = identifiers[identifier]

    /** The block a global state id belongs to, `null` outside `0` to [STATES] - 1. */
    fun block(state: Int): Block? {
        if (state < 0 || state >= states) return null
        val index = bases.binarySearch(state)
        return blocks[if (index >= 0) index else -index - 2]
    }

    /** The property values of a global state id, in name order. */
    fun values(state: Int): Map<String, String>? = block(state)?.let { it.schema.values(state - it.base) }

    /** The registry entries in the format [org.libreblock.data.registries.registries.Registries.load] reads: id, property values, states and default state. */
    fun entries(): Map<String, Map<String, Any>> = blocks.associate { block ->
        block.identifier.toString() to mapOf(
            "id" to block.id,
            "properties" to block.schema.properties.associate { it.name to it.values },
            "states" to block.states.associate { it.toString() to mapOf("properties" to block.schema.values(it - block.base)) },
            "default_state" to block.default,
        )
    }
}
