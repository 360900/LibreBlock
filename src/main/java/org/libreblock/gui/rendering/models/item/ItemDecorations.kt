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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import kotlin.math.ceil
import kotlin.math.floor

/** Rules 40 and 42 to 45: item bars and oversized GUI items. */
object ItemDecorations {
    const val BUNDLE_FULL = 0xFFFF5454.toInt()
    const val BUNDLE = 0xFF7087FF.toInt()

    /** An exact weight num / den; null on 32-bit overflow. */
    data class Weight(val num: Int, val den: Int) {
        fun toFloat() = num.toFloat() / den

        operator fun plus(other: Weight): Weight? = runCatching {
            of(Math.addExact(Math.multiplyExact(num.toLong(), other.den.toLong()), Math.multiplyExact(other.num.toLong(), den.toLong())), Math.multiplyExact(den.toLong(), other.den.toLong()))
        }.getOrNull()

        operator fun times(count: Int): Weight? = runCatching { of(Math.multiplyExact(num.toLong(), count.toLong()), den.toLong()) }.getOrNull()

        companion object {
            val ZERO = Weight(0, 1)
            val NESTED = Weight(1, 16)

            fun of(num: Long, den: Long): Weight? {
                val gcd = gcd(Math.abs(num), Math.abs(den)).coerceAtLeast(1)
                val n = num / gcd
                val d = den / gcd
                if (n !in Int.MIN_VALUE..Int.MAX_VALUE || d !in 1..Int.MAX_VALUE) return null
                return Weight(n.toInt(), d.toInt())
            }

            private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
        }
    }

    fun visible(stack: ItemStack): Boolean {
        if (!ItemStackComponents.isDamageable(stack)) return false
        return damage(stack) > 0
    }

    private fun damage(stack: ItemStack) = (ItemStackComponents.damage(stack) ?: 0).coerceIn(0, ItemStackComponents.maxDamage(stack) ?: 0)

    fun width(damage: Int, max: Int) = floor(13.0f - damage * 13.0f / max + 0.5f).toInt().coerceIn(0, 13)

    fun color(damage: Int, max: Int): Int {
        val hue = maxOf(0.0f, (max - damage).toFloat() / max) / 3.0f
        val scaled = hue * 6.0f
        val sector = scaled.toInt() % 6
        val f = scaled - scaled.toInt()
        val q = 1.0f - f
        val t = 1.0f - (1.0f - f)
        val (r, g, b) = when (sector) {
            0 -> Triple(1.0f, t, 0.0f)
            1 -> Triple(q, 1.0f, 0.0f)
            2 -> Triple(0.0f, 1.0f, t)
            3 -> Triple(0.0f, q, 1.0f)
            4 -> Triple(t, 0.0f, 1.0f)
            else -> Triple(1.0f, 0.0f, q)
        }
        return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }

    private fun channel(value: Float) = (value * 255.0f).toInt().coerceIn(0, 255)

    fun width(stack: ItemStack) = width(damage(stack), ItemStackComponents.maxDamage(stack) ?: 1)

    fun color(stack: ItemStack) = color(damage(stack), ItemStackComponents.maxDamage(stack) ?: 1)

    fun bundleWidth(weight: Weight) = minOf(1 + (weight.num.toLong() * 12 / weight.den).toInt(), 13)

    fun bundleColor(weight: Weight) = if (weight.num >= weight.den) BUNDLE_FULL else BUNDLE

    /** The bundle contents weight; null without bundle contents, [Weight] 1 when it overflows. */
    fun bundleWeight(stack: ItemStack, registries: Registries?): Weight? {
        val contents = ItemStackComponents.get(stack, ItemStackComponents.BUNDLE_CONTENTS, registries) as? List<*> ?: return null
        return weight(contents, registries) ?: Weight(1, 1)
    }

    private fun weight(contents: List<*>, registries: Registries?): Weight? {
        var total = Weight.ZERO
        for (entry in contents) {
            val (unit, count) = when (entry) {
                is ItemStack -> unit(entry, registries) to entry.count
                is ItemStackTemplate -> {
                    val item = registries?.item?.getOrNull(entry.item)
                    val unit = if (item != null) {
                        unit(ItemStack(item, components = entry.components), registries)
                    } else {
                        val patch = entry.components
                        unit(patch[ItemStackComponents.BUNDLE_CONTENTS], patch[ItemStackComponents.BEES], patch.maxStackSize ?: 64, registries)
                    }
                    unit to entry.count
                }
                else -> continue
            }
            val entryWeight = unit?.times(count) ?: return null
            total = (total + entryWeight) ?: return null
        }
        return total
    }

    private fun unit(stack: ItemStack, registries: Registries?) = unit(
        ItemStackComponents.get(stack, ItemStackComponents.BUNDLE_CONTENTS, registries),
        ItemStackComponents.get(stack, ItemStackComponents.BEES, registries),
        ItemStackComponents.maxStackSize(stack),
        registries,
    )

    private fun unit(contents: Any?, bees: Any?, maxStack: Int, registries: Registries?): Weight? {
        if (contents is List<*>) return weight(contents, registries)?.plus(Weight.NESTED)
        if (bees is List<*> && bees.isNotEmpty()) return Weight(1, 1)
        return Weight.of(1, maxStack.toLong())
    }

    /** Width and colour of the bundle bar of a stack with bundle contents, else of its durability bar; null when no bar shows. */
    fun bar(stack: ItemStack, registries: Registries?): IntArray? {
        bundleWeight(stack, registries)?.let { return if (it.num > 0) intArrayOf(bundleWidth(it), bundleColor(it)) else null }
        if (!visible(stack)) return null
        return intArrayOf(width(stack), color(stack))
    }

    /** Rule 40: the image rectangle (x, y, width, height) of an oversized item at slot ([x], [y]), null when it fits the slot. */
    fun oversized(bounds: ItemBounds, x: Int, y: Int): IntArray? {
        val width = ceil(16.0f * bounds.sizeX).toInt()
        val height = ceil(16.0f * bounds.sizeY).toInt()
        if (width <= 16 && height <= 16) return null
        return intArrayOf(x + floor(16.0f * bounds.minX).toInt() + 8, y - floor(16.0f * bounds.maxY).toInt() + 8, width, height)
    }
}
