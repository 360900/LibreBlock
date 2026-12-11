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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.math.floor

sealed interface ItemTintSource {
    fun calculate(ctx: ItemResolveContext): Int

    data class Constant(val value: Int) : ItemTintSource {
        override fun calculate(ctx: ItemResolveContext): Int = opaque(value)
    }

    data class Dye(val defaultColor: Int) : ItemTintSource {
        override fun calculate(ctx: ItemResolveContext): Int {
            val dyed = ItemStackComponents.get(ctx.stack, ItemStackComponents.DYED_COLOR, ctx.registries) as? Number
            return if (dyed != null) opaque(dyed.toInt()) else defaultColor
        }
    }

    data class Grass(val temperature: Float, val downfall: Float) : ItemTintSource {
        override fun calculate(ctx: ItemResolveContext): Int = ctx.environment.grass(temperature, downfall)
    }

    data class Firework(val defaultColor: Int) : ItemTintSource {
        override fun calculate(ctx: ItemResolveContext): Int {
            val explosion = ItemStackComponents.get(ctx.stack, ItemStackComponents.FIREWORK_EXPLOSION, ctx.registries) as? Map<*, *>
                ?: return defaultColor
            val colors = explosion["colors"] as? List<*> ?: return defaultColor
            if (colors.isEmpty()) return defaultColor
            if (colors.size == 1) return opaque((colors[0] as Number).toInt())
            var r = 0
            var g = 0
            var b = 0
            for (entry in colors) {
                val c = (entry as Number).toInt()
                r += (c ushr 16) and 0xFF
                g += (c ushr 8) and 0xFF
                b += c and 0xFF
            }
            val n = colors.size
            return (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }

    data class Potion(val defaultColor: Int) : ItemTintSource {
        override fun calculate(ctx: ItemResolveContext): Int {
            val contents = ItemStackComponents.get(ctx.stack, ItemStackComponents.POTION_CONTENTS, ctx.registries) as? Map<*, *>
                ?: return opaque(defaultColor)
            val custom = contents["custom_color"] as? Number
            if (custom != null) return opaque(custom.toInt())
            val mixed = ctx.environment.potion(contents)
            return opaque(mixed ?: defaultColor)
        }
    }

    data class Team(val defaultColor: Int) : ItemTintSource {
        override fun calculate(ctx: ItemResolveContext): Int {
            val teamColor = ctx.livingOwner?.teamColor
            return opaque(teamColor ?: defaultColor)
        }
    }

    data class CustomModelData(val index: Int, val defaultColor: Int) : ItemTintSource {
        override fun calculate(ctx: ItemResolveContext): Int {
            val cmd = ItemStackComponents.get(ctx.stack, ItemStackComponents.CUSTOM_MODEL_DATA, ctx.registries) as? Map<*, *>
            val colors = cmd?.get("colors") as? List<*>
            val value = colors?.getOrNull(index) as? Number
            return opaque(value?.toInt() ?: defaultColor)
        }
    }

    companion object {
        const val GRASS_FALLBACK = 0xFFFF00FF.toInt()
        const val VANILLA_FIREWORK_DEFAULT = -7697782
        const val VANILLA_POTION_DEFAULT = -13083194

        fun opaque(color: Int): Int = color or (0xFF shl 24)

        fun parseColor(value: Any?, field: String): Int = when (value) {
            is Number -> value.toInt()
            is List<*> -> {
                if (value.size != 3) throw ItemDefinitionParseException("Color array $field requires 3 floats, got ${value.size}")
                val r = floor(255.0 * (value[0] as? Number ?: throw ItemDefinitionParseException("Invalid $field[0]")).toDouble()).toInt() and 0xFF
                val g = floor(255.0 * (value[1] as? Number ?: throw ItemDefinitionParseException("Invalid $field[1]")).toDouble()).toInt() and 0xFF
                val b = floor(255.0 * (value[2] as? Number ?: throw ItemDefinitionParseException("Invalid $field[2]")).toDouble()).toInt() and 0xFF
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }

            null -> throw ItemDefinitionParseException("Missing required color field $field")
            else -> throw ItemDefinitionParseException("Invalid color $field: $value")
        }

        fun parse(data: Any?): ItemTintSource {
            if (data !is Map<*, *>) throw ItemDefinitionParseException("Tint source must be an object")
            @Suppress("UNCHECKED_CAST")
            data as JsonObject
            val typeStr = data["type"]?.toString() ?: throw ItemDefinitionParseException("Missing tint source type")
            val type = ResourceLocation.of(typeStr)
            if (type.namespace != "minecraft") throw ItemDefinitionParseException("Unknown tint source type: $type")
            return when (type.path) {
                "constant" -> Constant(parseColor(data["value"], "value"))
                "dye" -> Dye(parseColor(data["default"], "default"))
                "grass" -> {
                    val temp = (data["temperature"] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Missing grass temperature")
                    val down = (data["downfall"] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Missing grass downfall")
                    if (temp !in 0.0f..1.0f || down !in 0.0f..1.0f) {
                        throw ItemDefinitionParseException("Grass tint temperature/downfall out of 0..1: $temp, $down")
                    }
                    Grass(temp, down)
                }

                "firework" -> Firework(parseColor(data["default"], "default"))
                "potion" -> Potion(parseColor(data["default"], "default"))
                "team" -> Team(parseColor(data["default"], "default"))
                "custom_model_data" -> {
                    val index = (data["index"] as? Number)?.toInt() ?: 0
                    if (index < 0) throw ItemDefinitionParseException("Negative custom_model_data tint index: $index")
                    CustomModelData(index, parseColor(data["default"], "default"))
                }

                else -> throw ItemDefinitionParseException("Unknown tint source type: $type")
            }
        }

        /** The weighted mean of visible effect colours (rgb, amplifier); null without weight. */
        fun mix(effects: List<Pair<Int, Int>>): Int? {
            var red = 0
            var green = 0
            var blue = 0
            var total = 0
            for ((color, amplifier) in effects) {
                val weight = amplifier + 1
                red += weight * ((color shr 16) and 0xFF)
                green += weight * ((color shr 8) and 0xFF)
                blue += weight * (color and 0xFF)
                total += weight
            }
            if (total == 0) return null
            return opaque(((red / total) shl 16) or ((green / total) shl 8) or (blue / total))
        }
    }
}
