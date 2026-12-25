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

package org.libreblock.gui.rendering.gui.widgets

import org.libreblock.gui.rendering.RenderContext
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

fun interface GlyphWidths {
    fun advance(codePoint: Int): Float

    fun width(text: CharSequence): Int {
        var total = 0.0f
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            total += advance(cp)
            i += Character.charCount(cp)
        }
        return ceil(total).toInt()
    }

    /** Length in UTF-16 units of the longest prefix not wider than [limit] */
    fun prefixLength(text: CharSequence, limit: Int): Int {
        var total = 0.0f
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            total += advance(cp)
            if (total > limit) break
            i += Character.charCount(cp)
        }
        return i
    }

    /** Length in UTF-16 units of the longest suffix not wider than [limit] */
    fun suffixLength(text: CharSequence, limit: Int): Int {
        var total = 0.0f
        var i = text.length
        while (i > 0) {
            val cp = Character.codePointBefore(text, i)
            total += advance(cp)
            if (total > limit) break
            i -= Character.charCount(cp)
        }
        return text.length - i
    }

    fun ellipsize(text: String, limit: Int): String = text.substring(0, prefixLength(text, limit - width(ELLIPSIS))) + ELLIPSIS

    companion object {
        /** In the default font of [context], as it is when they are asked for. */
        fun of(context: RenderContext) = GlyphWidths { context.font.default[it]?.advance ?: 0.0f }

        const val ELLIPSIS = "..."
        const val LINE_HEIGHT = 9
    }
}

data class TextLine(val begin: Int, val end: Int) {
    operator fun contains(index: Int) = index in begin..end
}

object TextWrap {
    fun lines(text: String, width: Int, glyphs: GlyphWidths): List<String> = wrap(text, width, glyphs).map { text.substring(it.begin, it.end) }

    fun wrap(text: String, width: Int, glyphs: GlyphWidths): List<TextLine> {
        val lines: MutableList<TextLine> = mutableListOf()
        var begin = 0
        var lastSpace = -1
        var lineWidth = 0.0f
        var visible = false
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val count = Character.charCount(cp)
            if (cp == '\n'.code) {
                lines += TextLine(begin, i)
                begin = i + 1; lastSpace = -1; lineWidth = 0.0f; visible = false
                i += count
                continue
            }
            if (cp == ' '.code) lastSpace = i
            val w = glyphs.advance(cp)
            lineWidth += w
            if (lineWidth > width && visible) {
                if (lastSpace >= begin && lastSpace >= 0) {
                    lines += TextLine(begin, lastSpace)
                    begin = lastSpace + 1
                    i = begin
                } else {
                    lines += TextLine(begin, i)
                    begin = i
                }
                lastSpace = -1; lineWidth = 0.0f; visible = false
                continue
            }
            if (w > 0.0f) visible = true
            i += count
        }
        lines += TextLine(begin, text.length)
        return lines
    }
}

object ScrollingLabel {
    const val MARGIN = 2

    fun textTop(top: Int, bottom: Int) = (top + bottom - GlyphWidths.LINE_HEIGHT) / 2 + 1

    fun period(overflow: Int) = max(overflow * 0.5, 3.0)

    /** The monotonic millisecond clock labels scroll by */
    var clock: () -> Long = { System.nanoTime() / 1_000_000L }

    fun offset(overflow: Int, timeMs: Long): Int {
        val t = timeMs / 1000.0
        val a = sin(PI / 2 * cos(2 * PI * t / period(overflow))) / 2 + 0.5
        return (a * overflow).toInt()
    }

    /** Left edge of the label text; clipping to [left, right) applies when the text is wider than the box */
    fun textLeft(left: Int, right: Int, centre: Int, textWidth: Int, timeMs: Long): Int {
        val available = right - left
        if (textWidth > available) return left - offset(textWidth - available, timeMs)
        val half = textWidth / 2
        return centre.coerceIn(left + half, right - half) - half
    }

    fun buttonTextLeft(x: Int, width: Int, textWidth: Int, timeMs: Long) =
        textLeft(x + MARGIN, x + width - MARGIN, x + width / 2, textWidth, timeMs)

    const val INACTIVE_COLOR = 0xA0A0A0

    fun inactiveColor(rootColor: Int?) = rootColor ?: INACTIVE_COLOR
}
