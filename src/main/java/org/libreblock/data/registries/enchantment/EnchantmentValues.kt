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

package org.libreblock.data.registries.enchantment

import org.libreblock.data.language.translate.Translator
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.data.text.formatting.color.ChatColors
import java.util.Random
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** Level-based values, value effects and tooltip names of synchronized enchantments (data/synced-registries, 5.13). */
object EnchantmentValues {
    const val CROSSBOW_CHARGE_SECONDS = 1.25f

    /** The effect component [name] of an `effects` map, keyed with or without the default namespace. */
    fun component(effects: Map<*, *>, name: String): Any? = effects["minecraft:$name"] ?: effects[name]

    fun level(value: Any?, level: Int): Float {
        if (value is Number) return value.toFloat()
        val map = value as? Map<*, *> ?: throw IllegalArgumentException("Invalid level-based value $value")
        return when (map["type"].toString().removePrefix("minecraft:")) {
            "linear" -> map.float("base") + map.float("per_level_above_first") * (level - 1)
            "clamped" -> {
                val min = map.float("min")
                val max = map.float("max")
                require(max > min) { "Clamped maximum must exceed its minimum" }
                level(map["value"], level).coerceIn(min, max)
            }

            "fraction" -> {
                val denominator = level(map["denominator"], level)
                if (denominator == 0.0f) 0.0f else level(map["numerator"], level) / denominator
            }

            "levels_squared" -> (level * level).toFloat() + map.float("added")
            "exponent" -> level(map["base"], level).toDouble().pow(level(map["power"], level).toDouble()).toFloat()
            "lookup" -> {
                val values = map["values"] as List<*>
                if (level <= values.size) (values[level - 1] as Number).toFloat() else level(map["fallback"], level)
            }

            else -> throw IllegalArgumentException("Unknown level-based value type ${map["type"]}")
        }
    }

    fun apply(effect: Any?, level: Int, input: Float, random: Random = Random()): Float {
        val map = effect as? Map<*, *> ?: throw IllegalArgumentException("Invalid value effect $effect")
        return when (map["type"].toString().removePrefix("minecraft:")) {
            "add" -> input + level(map["value"], level)
            "multiply" -> input * level(map["factor"], level)
            "set" -> level(map["value"], level)
            "exponential" -> (input * level(map["base"], level).toDouble().pow(level(map["exponent"], level).toDouble())).toFloat()
            "all_of" -> (map["effects"] as List<*>).fold(input) { value, child -> apply(child, level, value, random) }
            "remove_binomial" -> input - removeBinomial(input, level(map["chance"], level), random)
            else -> throw IllegalArgumentException("Unknown value effect type ${map["type"]}")
        }
    }

    private fun removeBinomial(input: Float, chance: Float, random: Random): Float {
        if (input > 128 && input * chance >= 20 && input * (1 - chance) >= 20) {
            val mean = floor(input * chance)
            val deviation = sqrt(input * chance * (1 - chance))
            return (mean + random.nextGaussian() * deviation).roundToLong().coerceIn(0L, input.toLong()).toFloat()
        }
        var dropped = 0
        repeat(maxOf(0, ceil(input).toInt())) { if (random.nextFloat() < chance) dropped++ }
        return dropped.toFloat()
    }

    /** Crossbow charge ticks for the `crossbow_charge_time` effects of the item's enchantments, each with its level. */
    fun crossbowChargeTicks(effects: List<Pair<Any?, Int>>, random: Random = Random()): Int {
        var seconds = CROSSBOW_CHARGE_SECONDS
        for ((effect, level) in effects) seconds = apply(effect, level, seconds, random)
        return floor(maxOf(0.0f, seconds) * 20.0f).toInt()
    }

    /** Resolve component lists and signed RGB colors before appending the level as a sibling of the root. */
    fun name(description: Any?, level: Int, maxLevel: Int, curse: Boolean, translator: Translator? = null): ChatComponent {
        val parent = TextComponent(color = if (curse) ChatColors.RED else ChatColors.GRAY)
        val raw = if (description is ChatComponent) description.toNbt() else description
        val root = TextComponentDecoder.decode(raw ?: return ChatComponent.EMPTY)
        val text = if (level == 1 && maxLevel == 1) root else listOf(root, " ", mapOf("translate" to "enchantment.level.$level"))
        return ChatComponent.ofTree(text, translator, parent, false)
    }

    /** Entries of [order] (the `#minecraft:tooltip_order` tag) present in [enchantments] first, in tag order, then the rest. */
    fun <T, V> tooltipOrder(enchantments: Map<T, V>, order: Iterable<*>?): List<Pair<T, V>> {
        val result = ArrayList<Pair<T, V>>()
        val ordered = HashSet<Any?>()
        order?.forEach { enchantment ->
            ordered += enchantment
            @Suppress("UNCHECKED_CAST")
            enchantments[enchantment as T]?.let { result += enchantment to it }
        }
        for ((enchantment, level) in enchantments) if (enchantment !in ordered) result += enchantment to level
        return result
    }

    private fun Map<*, *>.float(key: String) = (this[key] as Number).toFloat()
}
