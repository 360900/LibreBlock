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

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.block.state.apply.BlockStateApply
import org.libreblock.gui.rendering.models.loader.BlockLoader
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

interface VariantBlockModel : DirectBlockModel {

    companion object {

        private fun parseVariant(block: Block, variant: String): BlockVariant? {
            val properties: MutableMap<BlockProperty<*>, Any> = mutableMapOf()
            for (pair in variant.split(',')) {
                val equals = pair.indexOf('=')
                if (equals <= 0) continue

                val (key, rawValue) = pair.split('=', limit = 2)

                try {
                    val (property, value) = BlockProperties.parseProperty(block, key, rawValue)
                    properties[property] = value
                } catch (error: Throwable) {
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Skipping block state variant $variant: $error" }
                    return null
                }
            }

            return properties
        }

        fun deserialize(loader: BlockLoader, block: Block, data: JsonObject): VariantBlockModel? {
            if (data.isEmpty()) return null

            val variants: MutableMap<BlockVariant, BlockStateApply> = LinkedHashMap(data.size)


            for ((variant, entry) in data) {
                val apply = BlockStateApply.deserialize(loader, entry) ?: continue
                if (data.size == 1 && (variant == "" || variant == "normal")) {
                    // no further conditions
                    return SingleVariantBlockModel(apply)
                }
                val parsed = parseVariant(block, variant) ?: continue
                variants[parsed] = apply
            }

            if (variants.isEmpty()) return null

            return PropertyVariantBlockModel(variants)
        }
    }
}
