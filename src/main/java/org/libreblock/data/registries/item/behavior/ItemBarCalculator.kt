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

package org.libreblock.data.registries.item.behavior

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import kotlin.math.abs
import kotlin.math.min

/**
 * Exact 32-bit rational fraction for bundle weight calculation (spec item/client-behavior statement 39).
 */
data class Rational(val num: Int, val den: Int) : Comparable<Rational> {
    init {
        require(den > 0) { "Denominator must be positive: $den" }
    }

    val isPositive: Boolean get() = num > 0
    val isAtLeastOne: Boolean get() = num >= den

    operator fun plus(other: Rational): Rational {
        val g = gcd(den, other.den)
        val a = den / g
        val b = other.den / g
        val newNum = Math.addExact(Math.multiplyExact(num, b), Math.multiplyExact(other.num, a))
        val newDen = Math.multiplyExact(a, other.den)
        return of(newNum, newDen)
    }

    operator fun times(factor: Int): Rational {
        val g = gcd(abs(factor), den)
        val newNum = Math.multiplyExact(num, factor / g)
        val newDen = den / g
        return of(newNum, newDen)
    }

    override fun compareTo(other: Rational): Int =
        (num.toLong() * other.den.toLong()).compareTo(other.num.toLong() * den.toLong())

    fun toFloat(): Float = num.toFloat() / den.toFloat()

    companion object {
        val ZERO = Rational(0, 1)
        val ONE = Rational(1, 1)
        val ONE_SIXTEENTH = Rational(1, 16)

        fun of(num: Int, den: Int): Rational {
            if (num == 0) return ZERO
            val g = gcd(abs(num), abs(den))
            val sign = if (den < 0) -1 else 1
            return Rational(sign * (num / g), sign * (den / g))
        }

        private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
    }
}

/**
 * Durability bar and bundle bar fill width and color formulas (spec item/client-behavior statements 38-39).
 */
object ItemBarCalculator {
    const val BUNDLE_FULL_COLOR = 0xFFFF5454.toInt()
    const val BUNDLE_PARTIAL_COLOR = 0xFF7087FF.toInt()

    data class BarState(val width: Int, val color: Int)

    /** Evaluates the item bar (bundle or durability) for [stack], or null when hidden. */
    fun evaluate(stack: ItemStack, itemLookup: (Any) -> Item? = { null }): BarState? {
        if (PerItemPredictions.isBundle(stack.item.identifier.path)) {
            return bundleBar(stack, itemLookup)
        }
        return durabilityBar(stack)
    }

    fun evaluate(stack: ItemStack, registries: Registries?): BarState? = evaluate(stack) { key ->
        when (key) {
            is Number -> registries?.item?.getOrNull(key.toInt())
            is String -> registries?.item?.get(ResourceLocation.of(key))
            is ResourceLocation -> registries?.item?.get(key)
            else -> null
        }
    }

    /** Statement 38.1: true iff damageable and clamped damage > 0. */
    fun isDurabilityBarVisible(stack: ItemStack): Boolean {
        if (!ItemData.isDamageable(stack)) return false
        val maxDamage = ItemData.maxDamage(stack) ?: return false
        val damage = (ItemData.damage(stack) ?: 0).coerceIn(0, maxDamage)
        return damage > 0
    }

    /** Statement 38.2: fill width in pixels (0..13) in single precision. */
    fun durabilityBarWidth(damage: Int, maxDamage: Int): Int {
        val raw = Math.round(13.0f - damage.toFloat() * 13.0f / maxDamage.toFloat())
        return raw.coerceIn(0, 13)
    }

    /** Statement 38.3: 24-bit RGB color (alpha 0; HUD forces alpha 255) using exact single-precision HSV. */
    fun durabilityBarColor(damage: Int, maxDamage: Int): Int {
        val ratio = (maxDamage - damage).toFloat() / maxDamage.toFloat()
        val h = if (ratio > 0.0f) ratio else 0.0f
        val hue = h / 3.0f
        val scaled = hue * 6.0f
        val sector = scaled.toInt() % 6
        val f = scaled - sector.toFloat()
        val r: Float
        val g: Float
        val b: Float
        when (sector) {
            0 -> {
                r = 1.0f
                g = 1.0f - (1.0f - f)
                b = 0.0f
            }

            1 -> {
                r = 1.0f - f
                g = 1.0f
                b = 0.0f
            }

            2 -> {
                r = 0.0f
                g = 1.0f
                b = 1.0f - (1.0f - f)
            }

            3 -> {
                r = 0.0f
                g = 1.0f - f
                b = 1.0f
            }

            4 -> {
                r = 1.0f - (1.0f - f)
                g = 0.0f
                b = 1.0f
            }

            else -> {
                r = 1.0f
                g = 0.0f
                b = 1.0f - f
            }
        }
        val ri = (r * 255.0f).toInt().coerceIn(0, 255)
        val gi = (g * 255.0f).toInt().coerceIn(0, 255)
        val bi = (b * 255.0f).toInt().coerceIn(0, 255)
        return (ri shl 16) or (gi shl 8) or bi
    }

    /** Statement 38: durability bar state, or null when hidden. */
    fun durabilityBar(stack: ItemStack): BarState? {
        if (!isDurabilityBarVisible(stack)) return null
        val maxDamage = ItemData.maxDamage(stack) ?: return null
        val damage = (ItemData.damage(stack) ?: 0).coerceIn(0, maxDamage)
        return BarState(durabilityBarWidth(damage, maxDamage), durabilityBarColor(damage, maxDamage))
    }

    /** Statement 39.1: exact bundle content weight, or null on 32-bit rational overflow. */
    fun bundleWeightOrNull(stack: ItemStack, itemLookup: (Any) -> Item? = { null }): Rational? {
        return try {
            computeBundleWeight(ItemData.templates(stack, "minecraft:bundle_contents"), itemLookup, depth = 0)
        } catch (_: ArithmeticException) {
            null
        }
    }

    /** Statement 39.1: safe bundle content weight falling back to 1 on overflow. */
    fun bundleWeight(stack: ItemStack, itemLookup: (Any) -> Item? = { null }): Rational =
        bundleWeightOrNull(stack, itemLookup) ?: Rational.ONE

    /** Statement 39.3: bundle bar width (1..13 when W > 0). */
    fun bundleBarWidth(weight: Rational): Int {
        if (!weight.isPositive) return 0
        val filled = 1 + ((weight.num.toLong() * 12L) / weight.den.toLong()).toInt()
        return min(filled, 13)
    }

    /** Statement 39.4: bundle bar ARGB color. */
    fun bundleBarColor(weight: Rational): Int =
        if (weight.isAtLeastOne) BUNDLE_FULL_COLOR else BUNDLE_PARTIAL_COLOR

    /** Statement 39: bundle bar state, or null when empty (W == 0). */
    fun bundleBar(stack: ItemStack, itemLookup: (Any) -> Item? = { null }): BarState? {
        val weight = bundleWeight(stack, itemLookup)
        if (!weight.isPositive) return null
        return BarState(bundleBarWidth(weight), bundleBarColor(weight))
    }

    private fun computeBundleWeight(entries: List<Any?>, itemLookup: (Any) -> Item?, depth: Int): Rational {
        if (depth > 64) throw ArithmeticException("Bundle nesting too deep")
        var total = Rational.ZERO
        for (entry in entries) {
            val (unit, count) = entryWeightAndCount(entry, itemLookup, depth) ?: continue
            total += unit * count
        }
        return total
    }

    private fun entryWeightAndCount(entry: Any?, itemLookup: (Any) -> Item?, depth: Int): Pair<Rational, Int>? {
        val stack = when (entry) {
            is ItemStack -> entry
            is ItemStackTemplate -> {
                val item = itemLookup(entry.item)
                if (item != null) ItemStack(item, entry.count, components = entry.components) else null
            }

            is Map<*, *> -> {
                val count = (entry["count"] as? Number)?.toInt() ?: 1
                val id = entry["id"]
                val item = id?.let(itemLookup)
                @Suppress("UNCHECKED_CAST")
                val compsMap = entry["components"] as? Map<String, Any?>
                if (item != null) {
                    val comps = if (compsMap != null) {
                        ItemComponents(added = compsMap.mapKeys { ResourceLocation.of(it.key) })
                    } else {
                        ItemComponents.EMPTY
                    }
                    ItemStack(item, count, components = comps)
                } else {
                    val nested = compsMap?.get("minecraft:bundle_contents") as? List<*>
                    if (nested != null) {
                        return (computeBundleWeight(nested, itemLookup, depth + 1) + Rational.ONE_SIXTEENTH) to count
                    }
                    val bees = compsMap?.get("minecraft:bees") as? List<*>
                    if (!bees.isNullOrEmpty()) return Rational.ONE to count
                    val maxStack = (compsMap?.get("minecraft:max_stack_size") as? Number)?.toInt() ?: 64
                    return Rational.of(1, maxStack.coerceAtLeast(1)) to count
                }
            }

            else -> null
        } ?: return null

        val unit = if (ItemData.has(stack, "minecraft:bundle_contents")) {
            computeBundleWeight(ItemData.templates(stack, "minecraft:bundle_contents"), itemLookup, depth + 1) + Rational.ONE_SIXTEENTH
        } else {
            val bees = ItemData[stack, "minecraft:bees"] as? List<*>
            if (!bees.isNullOrEmpty()) {
                Rational.ONE
            } else {
                Rational.of(1, ItemData.maxStackSize(stack).coerceAtLeast(1))
            }
        }
        return unit to stack.count
    }
}
