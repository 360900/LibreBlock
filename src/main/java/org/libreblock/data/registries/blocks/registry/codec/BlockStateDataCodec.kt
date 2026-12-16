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

package org.libreblock.data.registries.blocks.registry.codec

import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.util.KUtil.toResourceLocation

/** Block states in NBT and JSON (spec `data/block-states` 6.6): the full compound `{id, properties}`, or in the compact form a bare id for a default state. `null` is air. */
object BlockStateDataCodec {
    private const val ID = "id"
    private const val PROPERTIES = "properties"
    private const val AIR = "minecraft:air"

    /** Either form. Missing or malformed properties, unknown keys and unparseable values keep the default state's values; an unknown block resolves to air. */
    fun decode(registries: Registries, data: Any?): BlockState? {
        val id = when (data) {
            is String -> data
            is Map<*, *> -> data[ID] as? String
            else -> null
        } ?: throw IllegalArgumentException("Not a block state: $data")
        val block = registries.block.getOrDefault(id.toResourceLocation()) ?: throw IllegalArgumentException("Unknown block: $id")
        if (block.identifier == minecraft("air")) return null
        val default = block.states.default
        val manager = block.states as? PropertyStateManager ?: return default
        val properties = (data as? Map<*, *>)?.get(PROPERTIES) as? Map<*, *> ?: return default
        val values: MutableMap<BlockProperty<*>, Any> = HashMap()
        for (property in manager.properties.keys) {
            values[property] = manager.value(property, properties[property.name] as? String ?: continue) ?: continue
        }
        return default.withProperties(values)
    }

    /** Serialized value names in state order, also used by the debug overlay and F3+I. */
    fun properties(state: BlockState): Map<String, String> {
        val manager = state.block.states as? PropertyStateManager ?: return emptyMap()
        return state.properties.entries.sortedBy { it.key.name }.associate { (property, value) -> property.name to manager.name(property, value) }
    }

    /** The full form; singleton blocks have no properties. */
    fun encode(state: BlockState?): Map<String, Any> {
        if (state == null) return mapOf(ID to AIR)
        val properties = properties(state)
        if (properties.isEmpty()) return mapOf(ID to state.block.identifier.toString())
        return mapOf(ID to state.block.identifier.toString(), PROPERTIES to properties)
    }

    /** The compact form: a default state as its bare id. */
    fun encodeCompact(state: BlockState?): Any = if (state == null || state == state.block.states.default) state?.block?.identifier?.toString() ?: AIR else encode(state)
}
