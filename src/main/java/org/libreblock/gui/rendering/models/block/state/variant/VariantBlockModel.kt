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

package org.libreblock.gui.rendering.models.block.state.variant

import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.block.state.apply.BlockStateApply
import org.libreblock.gui.rendering.models.block.state.builder.condition.PropertyCondition
import org.libreblock.gui.rendering.models.loader.BlockLoader
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

interface VariantBlockModel : DirectBlockModel {

    companion object {

        fun parseVariant(block: Block, variant: String): BlockVariant? {
            if (variant.isEmpty()) return emptyMap()
            val properties: MutableMap<BlockProperty<*>, Any> = mutableMapOf()
            for (pair in variant.split(',')) {
                try {
                    val (key, value) = pair.split('=', limit = 2).takeIf { it.size == 2 } ?: throw IllegalArgumentException("Invalid pair $pair")
                    val property = PropertyCondition.property(block, key)
                    properties[property] = PropertyCondition.parse(property, value)
                } catch (error: Throwable) {
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Skipping block state variant $variant of $block: $error" }
                    return null
                }
            }

            return properties
        }

        fun BlockVariant.matches(properties: Map<BlockProperty<*>, Any>): Boolean {
            for ((property, value) in this) {
                if (properties[property] != value) return false
            }
            return true
        }

        fun deserialize(loader: BlockLoader, block: Block, data: Map<String, Any>): VariantBlockModel {
            if (data.isEmpty()) throw IllegalArgumentException("Empty variants of $block")
            if (data.size == 1) {
                val (variant, entry) = data.entries.first()
                if (variant == "") return SingleVariantBlockModel(BlockStateApply.deserialize(loader, entry) ?: throw IllegalArgumentException("Invalid variant of $block"))
            }
            val assigned: MutableMap<BlockVariant, BlockStateApply> = HashMap()

            for ((variant, entry) in data) {
                val parsed = parseVariant(block, variant) ?: continue
                val apply = BlockStateApply.deserialize(loader, entry) ?: continue

                for (state in block.states) {
                    if (!parsed.matches(state.properties)) continue
                    if (assigned.put(state.properties, apply) == null) continue
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Overlapping variant $variant of $block at $state" }
                    break
                }
            }

            return PropertyVariantBlockModel(assigned)
        }
    }
}
