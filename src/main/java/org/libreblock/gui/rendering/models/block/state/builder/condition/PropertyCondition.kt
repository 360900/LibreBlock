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

package org.libreblock.gui.rendering.models.block.state.builder.condition

import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.types.Block

class PropertyCondition(
    val conditions: Map<BlockProperty<*>, Array<Term>>,
) : BuilderCondition {

    override fun matches(properties: Map<BlockProperty<*>, Any>): Boolean {
        for ((property, terms) in this.conditions) {
            val value = properties[property] ?: return false
            if (terms.none { (it.value == value) != it.negated }) return false
        }

        return true
    }

    override fun toString() = "(${conditions.mapValues { it.value.toList() }})"

    data class Term(val value: Any, val negated: Boolean) {
        override fun toString() = if (negated) "!$value" else value.toString()
    }

    companion object {

        fun property(block: Block, name: String): BlockProperty<*> {
            return block.states.default.properties.keys.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown property $name of $block")
        }

        fun parse(property: BlockProperty<*>, value: String): Any {
            return try {
                property.parse(value)
            } catch (error: Throwable) {
                null
            } ?: throw IllegalArgumentException("Unknown value $value of property $property")
        }

        fun terms(property: BlockProperty<*>, value: String): Array<Term> {
            return value.split('|').map {
                val negated = it.startsWith('!')
                val raw = if (negated) it.substring(1) else it
                if (raw.isEmpty()) throw IllegalArgumentException("Empty term in $value")
                Term(parse(property, raw), negated)
            }.toTypedArray()
        }

        fun deserialize(block: Block, data: Map<String, Any>): PropertyCondition {
            if (data.isEmpty()) throw IllegalArgumentException("Empty condition")
            val properties: MutableMap<BlockProperty<*>, Array<Term>> = LinkedHashMap(data.size)

            for ((key, value) in data) {
                val property = property(block, key)
                properties[property] = terms(property, value.toString())
            }

            return PropertyCondition(properties)
        }
    }
}
