/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.container

import java.util.Random
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** The numeric rules of container screens (spec inventory/containers): placement, animated widgets, scroll lists and tooltips. */
object ContainerFormulas {
    const val BOOK_WIDTH = 147
    const val WIDE_SCREEN = 379

    /** Image left (common rule 3): centred, or beside a visible recipe book on a wide screen. */
    fun imageLeft(screenWidth: Int, imageWidth: Int, book: Boolean) = if (book && screenWidth >= WIDE_SCREEN) 177 + (screenWidth - imageWidth - 200) / 2 else (screenWidth - imageWidth) / 2

    fun imageTop(screenHeight: Int, imageHeight: Int) = (screenHeight - imageHeight) / 2

    /** Outside test of click rule 17, relative coordinates are absolute screen pixels. */
    fun outside(x: Double, y: Double, left: Int, top: Int, width: Int, height: Int, book: Boolean = false): Boolean {
        if (x >= left && y >= top && x < left + width && y < top + height) return false
        if (book && x > left - BOOK_WIDTH && x < left && y > top && y < top + height) return false
        return true
    }

    /** Furnace flame height (0 when not lit). */
    fun flame(lit: Int, duration: Int): Int {
        if (lit <= 0) return 0
        val total = if (duration == 0) 200 else duration
        return ceil((lit.toFloat() / total).coerceIn(0.0f, 1.0f) * 13.0f).toInt() + 1
    }

    fun arrow(progress: Int, total: Int): Int {
        if (progress == 0 || total == 0) return 0
        return ceil((progress.toFloat() / total).coerceIn(0.0f, 1.0f) * 24.0f).toInt()
    }

    fun brewingFuel(fuel: Int, total: Int) = if (total <= 0) 0 else ceil(18.0f * fuel / total).toInt().coerceIn(0, 18)

    fun brewingProgress(time: Int, total: Int) = if (time <= 0 || total <= 0) 0 else (28.0f * (1.0f - time.toFloat() / total)).toInt()

    private val BUBBLES = intArrayOf(29, 24, 20, 16, 11, 6, 0)

    fun bubbles(time: Int, total: Int) = if (time <= 0 || total <= 0) 0 else BUBBLES[(time / 2) % 7]

    private val MERCHANT_LEVELS = intArrayOf(0, 10, 70, 150, 250)

    /** Merchant experience bar: (filled width, future width), or null when only the background or nothing is drawn. */
    fun merchantBar(level: Int, xp: Int, future: Int): Pair<Int, Int>? {
        if (level !in 1..4) return null
        val min = MERCHANT_LEVELS[level - 1]
        val max = MERCHANT_LEVELS[level]
        if (xp < min) return null
        val factor = 102.0f / (max - min)
        val filled = minOf(floor(factor * (xp - min)).toInt(), 102)
        val next = if (future > 0) minOf(floor(future * factor).toInt(), 102 - filled) else 0
        return Pair(filled, next)
    }

    /** A vertical scroll list of the loom, stonecutter or merchant. */
    data class ScrollList(val height: Int, val step: Int, val gap: Int, val thumbWidth: Int, val thumbHeight: Int) {
        fun max(content: Int) = maxOf(0, content - height)

        fun thumbY(amount: Double, content: Int): Int {
            val max = max(content)
            if (max == 0) return 0
            return maxOf(0, amount.toInt() * (height - thumbHeight) / max)
        }

        /** The amount after focusing the button at content-relative [y] with [size] height: partly above or below the area it scrolls by its overhang plus one step. */
        fun reveal(amount: Double, y: Int, size: Int, content: Int): Double {
            val top = y - amount.toInt()
            val shift = when {
                top < 0 -> top - step
                top + size > height -> top + size - height + step
                else -> return amount
            }
            return (amount + shift).coerceIn(0.0, max(content).toDouble())
        }

        /** The new amount after a wheel event, or null when the list does not take it. */
        fun wheel(amount: Double, vertical: Double, content: Int): Double? {
            val max = max(content)
            if (max <= 0) return null
            return (amount - vertical * step).coerceIn(0.0, max.toDouble())
        }

        fun drag(amount: Double, dy: Double, mouseY: Double, top: Int, content: Int): Double {
            val max = max(content)
            return when {
                mouseY < top -> 0.0
                mouseY > top + height -> max.toDouble()
                else -> (amount + dy * maxOf(1, max) / maxOf(1, height - thumbHeight)).coerceIn(0.0, max.toDouble())
            }
        }
    }

    val LOOM = ScrollList(56, 14, 3, 12, 15)
    val STONECUTTER = ScrollList(54, 18, 3, 12, 15)
    val MERCHANT = ScrollList(139, 20, 1, 6, 27)

    /** Creative grid scroll rows R (creative rule 10.1). */
    fun creativeRows(items: Int) = (items + 8) / 9 - 5

    fun creativeStartRow(scroll: Float, items: Int) = maxOf((scroll * creativeRows(items) + 0.5f).toInt(), 0)

    fun creativeWheel(scroll: Float, amount: Double, items: Int): Float? {
        if (items <= 45) return null
        return (scroll - (amount / creativeRows(items)).toFloat()).coerceIn(0.0f, 1.0f)
    }

    fun creativeThumb(scroll: Float) = 18 + (95 * scroll).toInt()

    fun creativeDrag(mouseY: Double, top: Int) = ((mouseY - (top + 18) - 7.5) / 97.0).toFloat().coerceIn(0.0f, 1.0f)

    /** Tooltip size (tooltip rule 9.3): entry heights, k title lines; returns (width, height). */
    fun tooltipSize(widths: List<Int>, heights: List<Int>, titleLines: Int): Pair<Int, Int> {
        var height = heights.sum() - 2
        if (titleLines > 0 && titleLines < heights.size) height += 2
        return Pair(widths.maxOrNull() ?: 0, height)
    }

    /** Tooltip position at the mouse (tooltip rule 9.4). */
    fun tooltipAtMouse(mouseX: Int, mouseY: Int, width: Int, height: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        var x = mouseX + 12
        var y = mouseY - 12
        if (x + width > screenWidth) x = maxOf(mouseX - 12 - width, 4)
        if (y + height + 3 > screenHeight) y = screenHeight - height - 3
        return Pair(x, y)
    }

    /** Tooltip position for a keyboard-focused cell (tooltip rule 9.5). */
    fun tooltipAtCell(left: Int, top: Int, right: Int, bottom: Int, width: Int, height: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        var x = left + 3
        var y = bottom + 4
        if (y + height + 3 > screenHeight) y = top - height - 4
        if (x + width > screenWidth) x = maxOf(right - width - 3, 4)
        return Pair(x, y)
    }

    /** The follow rule: (body yaw, head yaw, head pitch) in degrees, for a model of height h and eye height e. */
    fun follow(x0: Int, y0: Int, x1: Int, y1: Int, scale: Float, offset: Float, height: Float, eye: Float, mouseX: Int, mouseY: Int): FloatArray {
        val t = height / 2.0f + offset
        val cx = (x0 + x1) / 2.0f
        val cy = (y0 + y1) / 2.0f + (t - eye) * scale
        val a = atan((cx - mouseX) * 0.025f)
        val b = atan((cy - mouseY) * 0.025f)
        return floatArrayOf(180.0f + 20.0f * a, 20.0f * a, -20.0f * b)
    }

    /**
     * Model placement of the follow rule: the model point (px, py, pz) in blocks, rotated by Rz(180°) × Rx([tilt] = 20b degrees),
     * raised by t, scaled by (s, s, −s) and moved to the rectangle centre; returns (screen x, screen y, z), larger z nearer the viewer.
     */
    fun modelPoint(x0: Int, y0: Int, x1: Int, y1: Int, scale: Float, offset: Float, height: Float, tilt: Float, px: Float, py: Float, pz: Float): FloatArray {
        val t = height / 2.0f + offset
        val angle = Math.toRadians(tilt.toDouble())
        val ry = (py * cos(angle) - pz * sin(angle)).toFloat()
        val rz = (py * sin(angle) + pz * cos(angle)).toFloat()
        return floatArrayOf((x0 + x1) / 2.0f - px * scale, (y0 + y1) / 2.0f + (t - ry) * scale, -rz * scale)
    }

    /** Beacon button x for button c of a tier 0 to 2 with count buttons. */
    fun beaconX(tier: Int, count: Int, column: Int): Int {
        if (tier == 3) return 167 + column * 24 - 46 / 2
        val width = count * 22 + (count - 1) * 2
        return 76 + 24 * column - width / 2
    }

    fun beaconY(tier: Int) = if (tier == 3) 47 else 22 + 25 * tier

    /** Active effect list (active effects rules 1 and 2): (x0, maximum row width, step), or null when nothing is drawn. */
    fun effects(left: Int, imageWidth: Int, screenWidth: Int, count: Int): Triple<Int, Int, Int>? {
        val x0 = left + imageWidth + 2
        val available = screenWidth - x0
        if (count == 0 || available < 32) return null
        val max = if (available >= 120) available - 7 else 32
        val step = if (count > 5) 132 / (count - 1) else 33
        return Triple(x0, max, step)
    }

    fun effectRowWidth(max: Int, name: Int, duration: Int) = minOf(max, maxOf(32 + name + 7, 32 + duration + 7))

    /** Carried item exponential smoothing for keyboard focus (common rule 7). */
    fun carriedStep(current: Double, target: Double, elapsedMs: Double): Double {
        if (elapsedMs <= 0.0) return current
        return current + (target - current) * (1.0 - exp(-elapsedMs / 50.0))
    }

    /** Enchantment table random name words: LibreBlock's own list, as long as the specified one so the random draws line up. */
    val ENCHANT_WORDS = arrayOf(
        "amber", "brook", "cinder", "dusk", "ember", "fern", "glimmer", "harrow", "iris", "juniper",
        "kestrel", "lumen", "marrow", "nettle", "orchard", "pebble", "quill", "rune", "sable", "thistle",
        "umber", "vale", "willow", "yarrow", "zephyr", "moss", "tide", "frost", "loam", "slate",
        "bramble", "hollow", "lantern", "cobalt", "drift", "ferrous", "gale", "hearth", "kiln", "meadow",
        "north", "opal", "prism", "quarry", "ripple", "shard", "tallow", "vesper", "wick", "alder",
        "birch", "copper", "dew", "flint", "grove", "heron", "ivy", "marsh", "oaken", "spindle",
        "vorlan", "quessa",
    )

    /** Generates 3 or 4 words from [ENCHANT_WORDS] using [random] (spec Enchantment table). */
    fun enchantmentWords(random: Random): String {
        val count = random.nextInt(2) + 3
        return buildString {
            for (i in 0 until count) {
                if (i > 0) append(' ')
                append(ENCHANT_WORDS[random.nextInt(ENCHANT_WORDS.size)])
            }
        }
    }

    /** Whether an amplifier gets an enchantment.level.(amplifier + 1) suffix (Active effects rule 4). */
    fun effectLevelSuffix(amplifier: Int): String? = if (amplifier in 1..9) "enchantment.level.${amplifier + 1}" else null

    /** Bundle shown stacks (Constants). */
    fun bundleShown(size: Int): Int {
        val empty = if (size % 4 == 0) 0 else 4 - size % 4
        return minOf(size, (if (size > 12) 11 else 12) - empty)
    }

    /** The left edge of the bundle preview, centred in a tooltip at [x] with the content [width]. */
    fun bundleLeft(x: Int, width: Int) = x + Math.floorDiv(width - 96, 2)

    /** The cell of shown stack [index]: cells are numbered from the bottom right, leftward and then up; with [more] stacks than shown, cell 0 holds their count. */
    fun bundleCellNumber(index: Int, shown: Int, more: Boolean) = shown - 1 - index + if (more) 1 else 0

    /** The position of [cell] in the bundle grid. */
    fun bundleCell(cell: Int, rows: Int) = Pair(72 - 24 * (cell % 4), 24 * (rows - 1 - cell / 4))

    /** The mouse position that the tooltip with the selected stack's name is placed at, for a preview at [top]. */
    fun bundleNameMouse(x: Int, width: Int, top: Int, nameWidth: Int) = Pair(x + width / 2 - 12 - nameWidth / 2, top - 15)

    /** One scroll event over a bundle slot with [shown] items (tooltip rule 8.2 to 8.5): (taken, new selected index); n = 0 does not take it. */
    fun bundleScroll(tracker: BundleScroll, current: Int, shown: Int, dx: Double, dy: Double): Pair<Boolean, Int> {
        if (shown <= 0) return Pair(false, current)
        val sign = tracker.scroll(dx, dy)
        return Pair(true, if (sign == 0) current else BundleScroll.select(current, shown, sign))
    }

    /** The running scroll totals of one bundle slot (tooltip rule 8.3 and 8.4). */
    class BundleScroll {
        private var horizontal = 0.0
        private var vertical = 0.0

        /** Adds one scroll event; returns the notch sign (+1 wheel up, -1 wheel down) or 0. */
        fun scroll(dx: Double, dy: Double): Int {
            horizontal = accumulate(horizontal, dx)
            vertical = accumulate(vertical, dy)
            val v = vertical.toInt()
            vertical -= v
            val h = horizontal.toInt()
            horizontal -= h
            val notch = if (v != 0) v else -h
            return Integer.signum(notch)
        }

        private fun accumulate(total: Double, amount: Double): Double {
            val base = if (total != 0.0 && Math.signum(amount) != Math.signum(total)) 0.0 else total
            return base + amount
        }

        companion object {
            /** The new selected index (rule 8.5) for n shown items. */
            fun select(current: Int, shown: Int, sign: Int): Int {
                var index = maxOf(-1, current - sign)
                while (index < 0) index += shown
                while (index >= shown) index -= shown
                return index
            }
        }
    }
}
