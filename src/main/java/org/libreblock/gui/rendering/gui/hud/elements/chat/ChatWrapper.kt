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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextCodePoints
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.WrapStyle
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.font.text.TextLayout

/** Splits a chat message into display lines (spec ui/chat statement 17); an object content is one placeholder glyph and stays whole (rendering/text statement 47). */
object ChatWrapper {

    /** A wrapped line; [pieces] start with the unstyled indent space when the line follows a width break. */
    class Line(val pieces: List<TextComponent>, val indent: Boolean) {
        val text: String get() = pieces.joinToString("") { it.message }

        fun component(): ChatComponent = BaseComponent(pieces.toMutableList<ChatComponent>())

        /** The pieces after the indent space. */
        val content: List<TextComponent> get() = if (indent) pieces.drop(1) else pieces

        /** Statement 17e and f: the content in display order by [reorder], with the indent space kept at the visual left. */
        fun display(reorder: (List<TextComponent>) -> List<TextComponent>): List<TextComponent> = if (indent) listOf(pieces.first()) + reorder(content) else reorder(pieces)
    }

    fun interface Advance {
        fun advance(codePoint: Int, style: TextComponent): Float
    }

    fun boldAdvance(advance: Float, style: TextComponent) = if (FormattingCodes.BOLD in style.formatting) advance + 1.0f else advance

    fun flatten(text: ChatComponent, pieces: MutableList<TextComponent> = mutableListOf()): List<TextComponent> {
        for (piece in TextVisit.styledPieces(text, TextVisit.MAX_PIECES)) {
            if (TextLayout.glyphs(piece).isNotEmpty()) pieces += piece
        }
        return pieces
    }

    fun wrap(text: ChatComponent, width: Int, advance: Advance): List<Line> {
        val pieces = flatten(text)
        val chars = ArrayList<Char>()
        val owners = ArrayList<Int>()
        for ((index, piece) in pieces.withIndex()) {
            for (char in TextLayout.glyphs(piece)) {
                chars += char
                owners += index
            }
        }
        val limit = maxOf(width, 1).toFloat()
        val lines = mutableListOf<Line>()
        var breakPiece: TextComponent? = null
        fun emit(start: Int, end: Int, indent: Boolean) {
            val line = mutableListOf<TextComponent>()
            if (indent) line += TextComponent(" ")
            var index = start
            while (index < end) {
                val owner = owners[index]
                var stop = index
                while (stop < end && owners[stop] == owner) stop++
                val fragment = index > 0 && owners[index - 1] == owner
                val piece = WrapStyle.after(breakPiece, pieces[owner])
                line += if (piece is ObjectComponent) piece else piece.copy(message = String(chars.subList(index, stop).toCharArray())).also { if (fragment) it.continuation = true }
                index = stop
            }
            lines += Line(line, indent)
        }

        var start = 0
        var x = 0.0f
        var space = -1
        var glyph = false
        var indent = false
        var newline = false
        var index = 0
        while (index < chars.size) {
            val char = chars[index]
            if (char == '\n') {
                emit(start, index, indent)
                breakPiece = pieces[owners[index]]
                start = index + 1; x = 0.0f; space = -1; glyph = false; indent = false; newline = true
                index++
                continue
            }
            val codePoint = if (char.isHighSurrogate() && chars.getOrNull(index + 1)?.isLowSurrogate() == true) Character.toCodePoint(char, chars[index + 1]) else if (char.isSurrogate()) TextCodePoints.REPLACEMENT else char.code
            val length = Character.charCount(codePoint)
            if (char == ' ') space = index
            val width = advance.advance(codePoint, pieces[owners[index]])
            x += width
            if (x > limit && glyph) {
                if (space >= 0) {
                    emit(start, space, indent)
                    breakPiece = pieces[owners[space]]
                    start = space + 1
                } else {
                    emit(start, index, indent)
                    breakPiece = pieces[owners[index]]
                    start = index
                }
                index = start; x = 0.0f; space = -1; glyph = false; indent = true; newline = false
                continue
            }
            if (width != 0.0f) glyph = true
            index += length
        }
        if (start < chars.size) emit(start, chars.size, indent) else if (newline) emit(start, start, false)
        if (lines.isEmpty()) lines += Line(emptyList(), false)
        return lines
    }
}
