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

package org.libreblock.gui.rendering.gui.widgets

import java.math.BigInteger

/** Validated nine-slice fields of a GUI sprite's sidecar metadata (spec rendering/textures rule 246, ui/widgets statement 25). */
internal data class GuiNineSliceMetadata(
    val width: Int,
    val height: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val stretchInner: Boolean = false,
)

/** Strict JSON parsing of GUI sprite scaling metadata; non-integral or out-of-range values are invalid, not truncated. */
internal object GuiScalingMetadata {
    private val BORDER_SIDES = setOf("left", "top", "right", "bottom")
    private val INT_MIN = BigInteger.valueOf(Int.MIN_VALUE.toLong())
    private val INT_MAX = BigInteger.valueOf(Int.MAX_VALUE.toLong())

    fun scaling(meta: Map<*, *>?): Map<*, *>? {
        val gui = meta?.get("gui") as? Map<*, *> ?: return null
        return gui["scaling"] as? Map<*, *>
    }

    fun nineSlice(meta: Map<*, *>?): GuiNineSliceMetadata? {
        val scaling = scaling(meta) ?: return null
        if (scaling["type"] != "nine_slice") return null
        val width = positiveInt(scaling["width"]) ?: return null
        val height = positiveInt(scaling["height"]) ?: return null
        val border = scaling["border"]
        val left: Int
        val top: Int
        val right: Int
        val bottom: Int
        when (border) {
            is Map<*, *> -> {
                if (border.keys != BORDER_SIDES) return null
                left = nonNegativeInt(border["left"]) ?: return null
                top = nonNegativeInt(border["top"]) ?: return null
                right = nonNegativeInt(border["right"]) ?: return null
                bottom = nonNegativeInt(border["bottom"]) ?: return null
            }
            else -> {
                val side = positiveInt(border) ?: return null
                left = side
                top = side
                right = side
                bottom = side
            }
        }
        if (left.toLong() + right.toLong() >= width.toLong() || top.toLong() + bottom.toLong() >= height.toLong()) return null
        val stretchInner = when (val value = scaling["stretch_inner"]) {
            null -> false
            is Boolean -> value
            else -> return null
        }
        return GuiNineSliceMetadata(width, height, left, top, right, bottom, stretchInner)
    }

    fun positiveInt(value: Any?): Int? = exactInt(value)?.takeIf { it > 0 }

    fun nonNegativeInt(value: Any?): Int? = exactInt(value)?.takeIf { it >= 0 }

    private fun exactInt(value: Any?): Int? = when (value) {
        is Byte -> value.toInt()
        is Short -> value.toInt()
        is Int -> value
        is Long -> value.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
        is BigInteger -> value.takeIf { it >= INT_MIN && it <= INT_MAX }?.toInt()
        else -> null
    }
}
