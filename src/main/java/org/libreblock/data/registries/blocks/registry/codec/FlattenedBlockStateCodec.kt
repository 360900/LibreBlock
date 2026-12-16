/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.cast.CollectionCast.asAnyMap
import de.bixilon.kutil.enums.inline.IntInlineSet
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.properties.list.BlockPropertyList
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.builder.BlockStateBuilder
import org.libreblock.data.registries.blocks.state.manager.BlockStateManager
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.blocks.state.manager.SingleStateManager
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.versions.Version
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet

object FlattenedBlockStateCodec {

    fun deserialize(block: Block, propertyList: BlockPropertyList, flags: IntInlineSet, data: JsonObject, version: Version, registries: Registries): BlockStateManager {
        val properties: MutableMap<BlockProperty<*>, MutableSet<Any>> = mutableMapOf()

        val states: MutableSet<BlockState> = ObjectOpenHashSet()
        val declaredData: Map<String, List<Any>>? = data["properties"]?.unsafeCast()
        val declaredOrder = declaredData != null
        val collected = LinkedHashMap<String, MutableList<String>>()
        val rawDeclared: Map<String, List<Any>> = declaredData ?: run {
            for (stateJson in data["states"].asAnyMap().values) {
                val values = (stateJson as? Map<*, *>)?.get("properties") as? Map<*, *> ?: continue
                for ((name, value) in values) {
                    val list = collected.getOrPut(name.toString()) { ArrayList() }
                    val raw = value.toString()
                    if (raw !in list) list += raw
                }
            }
            collected
        }
        val resolved: Map<String, BlockProperty<*>> = rawDeclared.mapValues { (name, values) ->
            BlockProperties.resolveProperty(name, values.map { it.toString() }, ordered = declaredOrder)
        }
        val unknown = resolved

        for ((stateId, stateJson) in data["states"].asAnyMap()) {
            val settings = BlockStateBuilder.of(block, propertyList, flags, registries, stateJson.unsafeCast(), unknown)
            val state = block.buildState(version, settings)

            states += state

            registries.blockState[stateId.toInt()] = state

            for ((property, value) in state.properties) {
                properties.getOrPut(property) { ObjectOpenHashSet() } += value
            }
        }

        val default = registries.blockState.forceGet(data["default_state"].toInt())!!

        if (states.size == 1) {
            return SingleStateManager(default)
        }
        val ordered: Map<BlockProperty<*>, Array<Any>?> = properties.mapValues { (property, values) ->
            if (declaredOrder) {
                rawDeclared[property.name]?.order(property, values)
            } else {
                val order = property.toList().filterNotNull().filter { it in values }
                if (order.size == values.size) order.toTypedArray() else null
            }
        }
        val names: Map<BlockProperty<*>, Array<String>> = if (declaredOrder) {
            ordered.filterValues { it != null }.mapValues { (property, _) -> rawDeclared[property.name]!!.map { it.toString() }.toTypedArray() }
        } else {
            val result = LinkedHashMap<BlockProperty<*>, Array<String>>()
            for ((property, values) in ordered) {
                if (values == null) continue
                val raw = rawDeclared[property.name].orEmpty()
                result[property] = Array(values.size) { index ->
                    raw.firstOrNull { runCatching { property.parse(if (it is String) it.lowercase() else it) == values[index] }.getOrDefault(false) }?.toString()
                        ?: values[index].toString().lowercase()
                }
            }
            result
        }

        return PropertyStateManager(ordered.mapValues { (property, values) -> values ?: properties[property]!!.toTypedArray() }, states, default, names)
    }

    /** [values] in the declared order of the property's values, index 0 first. */
    private fun List<Any>.order(property: BlockProperty<*>, values: Set<Any>): Array<Any>? {
        val ordered = map { raw -> runCatching { property.parse(if (raw is String) raw.lowercase() else raw) }.getOrNull() ?: return null }
        if (ordered.size != values.size || !values.containsAll(ordered)) return null
        return ordered.toTypedArray<Any>()
    }
}
