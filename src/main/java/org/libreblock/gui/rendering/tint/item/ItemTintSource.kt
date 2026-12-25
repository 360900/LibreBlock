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

package org.libreblock.gui.rendering.tint.item

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.potion.Potions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.protocol.network.session.play.PlaySession

class ItemTintContext(
    val grass: (temperature: Double, downfall: Double) -> Int = { _, _ -> 0xFFFF00FF.toInt() },
    val team: Int? = null,
    val effectColor: (Int) -> Int? = { null },
    val registries: Registries? = null,
) {

    companion object {
        val EMPTY = ItemTintContext()

        fun teamColor(owner: LivingEntity?): Int? {
            val team = when (owner) {
                null -> null
                is PlayerEntity -> owner.team
                else -> owner.uuid?.let { owner.session.scoreboard.getTeam(it.toString()) }
            }
            return team?.formatting?.color?.rgb
        }

        fun effectColor(session: PlaySession?): (Int) -> Int? = { id -> (session?.registries?.statusEffect?.getOrNull(id) as? Colored)?.color?.rgb }
    }
}

/** The item tint sources of 26.4 (rendering/item-glint-dye, rules 8 to 10). */
sealed interface ItemTintSource {

    fun evaluate(stack: ItemStack, context: ItemTintContext = ItemTintContext.EMPTY): Int

    data class Constant(val value: Int) : ItemTintSource {
        override fun evaluate(stack: ItemStack, context: ItemTintContext) = opaque(value)
    }

    data class Dye(val default: Int) : ItemTintSource {
        override fun evaluate(stack: ItemStack, context: ItemTintContext) = stack.components.dyedColor?.let { opaque(it) } ?: default
    }

    data class Grass(val temperature: Float, val downfall: Float) : ItemTintSource {
        init {
            require(temperature in 0.0f..1.0f && downfall in 0.0f..1.0f) { "Grass tint out of range: $temperature, $downfall" }
        }

        override fun evaluate(stack: ItemStack, context: ItemTintContext) = opaque(context.grass(temperature.toDouble(), downfall.toDouble()))
    }

    data class Firework(val default: Int) : ItemTintSource {
        override fun evaluate(stack: ItemStack, context: ItemTintContext): Int {
            val colors = ((stack.components[FIREWORK_EXPLOSION] as? Map<*, *>)?.get("colors") as? List<*>)?.map { (it as Number).toInt() }
            if (colors.isNullOrEmpty()) return default
            if (colors.size == 1) return opaque(colors[0])
            return average(colors.map { it to 1 })
        }
    }

    data class Potion(val default: Int) : ItemTintSource {
        override fun evaluate(stack: ItemStack, context: ItemTintContext): Int {
            val contents = stack.components[POTION_CONTENTS] as? Map<*, *> ?: return opaque(default)
            (contents["custom_color"] as? Number)?.let { return opaque(it.toInt()) }
            val potion = Potions.weights(Potions.of(contents, context.registries)?.effects.orEmpty(), context.registries)
            val effects = potion + (contents["custom_effects"] as? List<*>).orEmpty().mapNotNull { effect ->
                effect as Map<*, *>
                val details = effect["details"] as Map<*, *>
                if (details["show_particles"] != true) return@mapNotNull null
                val color = context.effectColor((effect["type_id"] as Number).toInt()) ?: return@mapNotNull null
                color to (details["amplifier"] as Number).toInt() + 1
            }
            if (effects.isEmpty()) return opaque(default)
            return average(effects)
        }
    }

    data class Team(val default: Int) : ItemTintSource {
        override fun evaluate(stack: ItemStack, context: ItemTintContext) = opaque(context.team ?: default)
    }

    data class CustomModelData(val index: Int, val default: Int) : ItemTintSource {
        init {
            require(index >= 0) { "Negative custom model data index: $index" }
        }

        override fun evaluate(stack: ItemStack, context: ItemTintContext): Int {
            val colors = (stack.components[CUSTOM_MODEL_DATA] as? Map<*, *>)?.get("colors") as? List<*>
            return opaque((colors?.getOrNull(index) as? Number)?.toInt() ?: default)
        }
    }

    companion object {
        private val FIREWORK_EXPLOSION = minecraft("firework_explosion")
        private val POTION_CONTENTS = minecraft("potion_contents")
        private val CUSTOM_MODEL_DATA = minecraft("custom_model_data")

        fun opaque(color: Int) = color or (0xFF shl 24)

        /** The opaque weighted mean of the 8 bit channels, by integer division. */
        private fun average(colors: List<Pair<Int, Int>>): Int {
            var red = 0
            var green = 0
            var blue = 0
            var weight = 0
            for ((color, w) in colors) {
                red += w * (color shr 16 and 0xFF)
                green += w * (color shr 8 and 0xFF)
                blue += w * (color and 0xFF)
                weight += w
            }
            return opaque((red / weight shl 16) or (green / weight shl 8) or (blue / weight))
        }

        private fun channel(value: Any?): Int {
            val product = (value as Number).toFloat() * 255.0f
            return kotlin.math.floor(product).toInt() and 0xFF
        }

        /** An RGB color: a packed integer, or 3 floats with alpha 255 (protocol/item-components, rule 3). */
        fun parseRgb(value: Any?): Int = when (value) {
            is Number -> value.toInt()
            is List<*> -> {
                require(value.size == 3) { "Invalid RGB color: $value" }
                opaque((channel(value[0]) shl 16) or (channel(value[1]) shl 8) or channel(value[2]))
            }

            else -> throw IllegalArgumentException("Invalid RGB color: $value")
        }

        fun parse(data: Any?): ItemTintSource {
            require(data is Map<*, *>) { "Invalid tint source: $data" }
            return when (val type = data["type"]?.toString()?.let { if (':' in it) it else "minecraft:$it" }) {
                "minecraft:constant" -> Constant(parseRgb(data["value"]))
                "minecraft:dye" -> Dye(parseRgb(data["default"]))
                "minecraft:grass" -> Grass((data["temperature"] as Number).toFloat(), (data["downfall"] as Number).toFloat())
                "minecraft:firework" -> Firework(parseRgb(data["default"]))
                "minecraft:potion" -> Potion(parseRgb(data["default"]))
                "minecraft:team" -> Team(parseRgb(data["default"]))
                "minecraft:custom_model_data" -> CustomModelData((data["index"] as Number?)?.toInt() ?: 0, parseRgb(data["default"]))
                else -> throw IllegalArgumentException("Unknown tint source: $type")
            }
        }

        /** The tints of the model an item definition resolves to by default. */
        fun ofDefinition(model: Any?): List<ItemTintSource> {
            val data = model as? Map<*, *> ?: return emptyList()
            return when (data["type"]?.toString()?.substringAfter(':')) {
                "model" -> (data["tints"] as? List<*>)?.map { parse(it) } ?: emptyList()
                "composite" -> (data["models"] as? List<*>)?.firstNotNullOfOrNull { ofDefinition(it).ifEmpty { null } } ?: emptyList()
                "condition" -> ofDefinition(data["on_false"])
                "select", "range_dispatch", "overrides" -> ofDefinition(data["fallback"])
                else -> emptyList()
            }
        }
    }
}
