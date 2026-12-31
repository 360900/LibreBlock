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

package org.libreblock.gui.rendering.font.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.WrapStyle
import org.libreblock.data.text.bidi.BidiUtil
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.RasterizedCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.component.TextComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.BOLD_GROW
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.ITALIC_OFFSET
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.ITALIC_SHEAR
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

object TextLayout {

    /**
     * Whether ([x], [y]), in text pixels relative to the text top, is in the hit area of [glyph] drawn at [pen]: its quad, grown for bold, sheared for italic
     * and extended by the shadow, or its advance over the line for a glyph that draws nothing. A sprite is only hit once it is drawn.
     */
    fun hit(glyph: CodePointRenderer, pen: Float, bold: Boolean, italic: Boolean, shadow: Boolean, x: Float, y: Float): Boolean {
        val reach = reach(glyph, bold, shadow)
        if (y < reach.top || y >= reach.bottom) return false
        if (glyph.isSprite) return (glyph !is ObjectCodePointRenderer || glyph.drawn) && x >= pen && x < pen + glyph.quadWidth
        if (!glyph.draws) return x >= pen && x < pen + glyph.getAdvance(bold)
        val top = glyph.topOffset
        val shear = if (italic) minOf(ITALIC_OFFSET - ITALIC_SHEAR * top, ITALIC_OFFSET - ITALIC_SHEAR * (top + glyph.quadHeight)) else 0.0f
        return x >= pen + glyph.leftBearing + shear - (if (bold) BOLD_GROW else 0.0f) && x < pen + glyph.getAdvance(bold)
    }

    private val CodePointRenderer.draws get() = this is RasterizedCodePointRenderer && quadWidth > 0.0f && quadHeight > 0.0f

    /** The rows in which [glyph] can be [hit] */
    fun reach(glyph: CodePointRenderer, bold: Boolean, shadow: Boolean): Reach {
        if (glyph.isSprite) return Reach(glyph.topOffset, glyph.topOffset + glyph.quadHeight)
        if (!glyph.draws) return Reach(0.0f, LINE_HEIGHT.toFloat())
        val grow = if (bold) BOLD_GROW else 0.0f
        return Reach(glyph.topOffset - grow, glyph.topOffset + glyph.quadHeight + grow + if (shadow) glyph.shadowOffset else 0.0f)
    }

    /** From [top], in text pixels relative to the text top, to [bottom], which is not part of it */
    class Reach(val top: Float, val bottom: Float)

    /** The union of the quads and rectangles a draw adds, floored and ceiled; nothing hits while it is empty. */
    class Bounds : CharVertexConsumer {
        private var left = Float.POSITIVE_INFINITY
        private var top = Float.POSITIVE_INFINITY
        private var right = Float.NEGATIVE_INFINITY
        private var bottom = Float.NEGATIVE_INFINITY

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = add(start.x, start.y, end.x, end.y)

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            add(start.x + minOf(topShift, bottomShift), start.y, end.x + maxOf(topShift, bottomShift), end.y)
        }

        private fun add(left: Float, top: Float, right: Float, bottom: Float) {
            this.left = minOf(this.left, left)
            this.top = minOf(this.top, top)
            this.right = maxOf(this.right, right)
            this.bottom = maxOf(this.bottom, bottom)
        }

        /** Whether [position] is inside without the rounding, so also in the bounds of any larger text with this one */
        fun covers(position: Vec2f) = position.x >= left && position.x < right && position.y >= top && position.y < bottom

        operator fun contains(position: Vec2f) = position.x >= floor(left) && position.x < ceil(right) && position.y >= floor(top) && position.y < ceil(bottom)
    }

    /** The [Bounds] of [text], already in visual order, drawn with [properties] at the origin within [maxSize]. */
    fun bounds(text: ChatComponent, fonts: FontManager, properties: TextRenderProperties, maxSize: Vec2f = Vec2f.MAX): Bounds {
        val info = TextRenderInfo(maxSize)
        ChatComponentRenderer.renderVisual(TextOffset(), fonts, properties, info, null, null, text)
        info.rewind()
        return Bounds().also { ChatComponentRenderer.renderVisual(TextOffset(), fonts, properties, info, it, null, text) }
    }

    const val LINE_HEIGHT = 9
    const val VISIT_LIMIT = 65536
    const val ELLIPSIS = "..."

    data class Line(val text: BaseComponent, val wrapped: Boolean)

    fun pieces(text: ChatComponent): List<TextComponent> {
        return TextVisit.styledPieces(text, VISIT_LIMIT).filter { glyphs(it).isNotEmpty() }
    }

    inline fun forEachCodePoint(text: String, action: (start: Int, end: Int, codePoint: Int) -> Boolean) {
        var index = 0
        while (index < text.length) {
            val char = text[index]
            val start = index
            val codePoint = when {
                char.isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate() -> Character.toCodePoint(char, text[index + 1])
                char.isSurrogate() -> TextComponentRenderer.REPLACEMENT
                else -> char.code
            }
            index += if (codePoint > 0xFFFF) 2 else 1
            if (!action(start, index, codePoint)) return
        }
    }

    /** Whether any drawn piece is obfuscated, so its glyphs change every time it is drawn (rendering/text statement 31) */
    fun obfuscated(text: ChatComponent) = pieces(text).any { FormattingCodes.OBFUSCATED in it.formatting }

    /** Whether an object piece still waits for its texture, so the text has to be drawn again until it is there */
    fun pending(text: ChatComponent, fonts: FontManager) = waiting(text, fonts).isNotEmpty()

    /** The object glyphs that still wait for their texture */
    fun waiting(text: ChatComponent, fonts: FontManager) = pieces(text).mapNotNull { if (it is ObjectComponent) (fonts.getObject(it.sprite) as? ObjectCodePointRenderer)?.takeIf { glyph -> glyph.pending } else null }

    /** The code points a piece draws: an object draws only its placeholder (spec statement 47). */
    fun glyphs(text: TextComponent): String = if (text is ObjectComponent) ObjectComponent.PLACEHOLDER.toString() else text.message

    fun advance(fonts: FontManager, text: TextComponent, codePoint: Int): Float {
        return fonts.glyph(text, codePoint).getAdvance(FormattingCodes.BOLD in text.formatting)
    }

    fun wrapAdvance(fonts: FontManager, text: TextComponent, codePoint: Int): Float {
        val wrap = text.wrap
        if (wrap == null || wrap.resets == 0) return advance(fonts, text, codePoint)
        return fonts.glyph(fonts.default, codePoint).getAdvance(FormattingCodes.BOLD in wrap.formatting)
    }

    fun widthF(text: ChatComponent, fonts: FontManager): Float {
        var width = 0.0f
        for (piece in pieces(text)) {
            forEachCodePoint(glyphs(piece)) { _, _, codePoint -> width += advance(fonts, piece, codePoint); true }
        }
        return width
    }

    fun width(text: ChatComponent, fonts: FontManager): Int = ceil(widthF(text, fonts)).toInt()

    fun width(text: String, fonts: FontManager): Int = width(ChatComponent.of(text, ignoreJson = true), fonts)

    fun prefix(text: String, width: Float, fonts: FontManager): String {
        var remaining = width
        var end = 0
        forEachCodePoint(text) { _, next, codePoint ->
            remaining -= fonts.glyph(fonts.default, codePoint).advance
            if (remaining < 0.0f) return@forEachCodePoint false
            end = next
            true
        }
        return text.substring(0, end)
    }

    fun suffix(text: String, width: Float, fonts: FontManager): String {
        val starts = ArrayList<Pair<Int, Int>>()
        forEachCodePoint(text) { start, _, codePoint -> starts += start to codePoint; true }
        var total = 0.0f
        var start = text.length
        for ((index, codePoint) in starts.asReversed()) {
            total += fonts.glyph(fonts.default, codePoint).advance
            if (total > width) break
            start = index
        }
        return text.substring(start)
    }

    fun prefix(text: ChatComponent, width: Float, fonts: FontManager): BaseComponent = prefix(text, width) { piece, codePoint -> advance(fonts, piece, codePoint) }

    fun prefix(text: ChatComponent, width: Float, glyphAdvance: (TextComponent, Int) -> Float): BaseComponent {
        val result = BaseComponent()
        var remaining = width
        for (piece in pieces(text)) {
            var end = 0
            var stopped = false
            forEachCodePoint(glyphs(piece)) { _, next, codePoint ->
                remaining -= glyphAdvance(piece, codePoint)
                if (remaining < 0.0f) {
                    stopped = true
                    return@forEachCodePoint false
                }
                end = next
                true
            }
            if (end > 0) result += if (stopped) piece.copy(message = glyphs(piece).substring(0, end)) else piece
            if (stopped) break
        }
        return result
    }

    fun ellipsis(text: ChatComponent, width: Float, fonts: FontManager): BaseComponent {
        val ellipsis = TextComponent(ELLIPSIS)
        val prefix = prefix(text, width - width(ellipsis, fonts), fonts)
        prefix += ellipsis
        return prefix
    }

    /** The style of [text]'s root: its decoded root style, the piece itself (or the root it was unwrapped from), else its first styled piece. */
    fun rootStyle(text: ChatComponent): TextComponent? = when (text) {
        is BaseComponent -> text.rootStyle ?: pieces(text).firstOrNull()
        is TextComponent -> text.root ?: text
        else -> null
    }

    /** [text] wrapped at [width] into at most [maxLines] lines; when more are needed the last kept line is cut to end with `...` in the root style of [text]. */
    fun clampLines(text: ChatComponent, width: Float, maxLines: Int, fonts: FontManager): List<ChatComponent> {
        val lines = split(text, width, fonts).map { it.text }
        if (lines.size <= maxLines) return lines
        val last = lines[maxLines - 1]
        val style = rootStyle(text)
        val ellipsis = if (style == null) TextComponent(ELLIPSIS) else TextComponent(ELLIPSIS, style.color, style.formatting.copy(), style.font, style.clickEvent, style.hoverEvent, style.shadowColor, style.insertion).also { it.cleared = style.cleared }
        val cut = prefix(last, widthF(last, fonts) - width(ellipsis, fonts), fonts)
        return lines.subList(0, maxLines - 1) + listOf<ChatComponent>(BaseComponent(cut, ellipsis))
    }

    fun split(text: ChatComponent, width: Float, fonts: FontManager): List<Line> = split(text, width) { piece, codePoint -> wrapAdvance(fonts, piece, codePoint) }

    fun split(text: ChatComponent, width: Float, glyphAdvance: (TextComponent, Int) -> Float): List<Line> {
        val limit = max(width, 1.0f)
        val pieces = pieces(text)
        val lines = ArrayList<Line>()
        var current = BaseComponent()
        var lineWidth = 0.0f
        var accepted = false
        var space: Pair<Int, Int>? = null
        var wrapped = false
        var pending = false

        fun end(next: Boolean) {
            lines += Line(current, wrapped)
            current = BaseComponent()
            lineWidth = 0.0f
            accepted = false
            space = null
            wrapped = next
        }

        var pieceIndex = 0
        var charIndex = 0
        var lineStart = 0 to 0
        var breakPiece: TextComponent? = null
        while (pieceIndex < pieces.size) {
            val piece = pieces[pieceIndex]
            val text = glyphs(piece)
            if (charIndex >= text.length) {
                pieceIndex++
                charIndex = 0
                continue
            }
            val raw = text.codePointAt(charIndex)
            val next = charIndex + Character.charCount(raw)
            val codePoint = if (Character.isSurrogate(text[charIndex]) && next == charIndex + 1) TextComponentRenderer.REPLACEMENT else raw

            if (codePoint == '\n'.code) {
                current = slice(pieces, lineStart, pieceIndex to charIndex, breakPiece)
                end(false)
                pending = true
                breakPiece = piece
                lineStart = pieceIndex to next
                charIndex = next
                continue
            }
            pending = false
            if (codePoint == ' '.code) space = pieceIndex to charIndex
            val advance = glyphAdvance(piece, codePoint)
            lineWidth += advance
            if (!accepted) {
                if (advance != 0.0f) accepted = true
            } else if (lineWidth > limit) {
                val breakAt = space
                if (breakAt != null) {
                    current = slice(pieces, lineStart, breakAt, breakPiece)
                    val after = breakAt.second + 1
                    lineStart = breakAt.first to after
                } else {
                    current = slice(pieces, lineStart, pieceIndex to charIndex, breakPiece)
                    lineStart = pieceIndex to charIndex
                }
                breakPiece = pieces[lineStart.first]
                end(true)
                pieceIndex = lineStart.first
                charIndex = lineStart.second
                continue
            }
            charIndex = next
        }
        val rest = slice(pieces, lineStart, pieces.size to 0, breakPiece)
        if (rest.parts.isNotEmpty()) {
            current = rest
            end(false)
        } else if (pending) {
            end(false)
        }
        return lines
    }

    private fun slice(pieces: List<TextComponent>, start: Pair<Int, Int>, end: Pair<Int, Int>, breakPiece: TextComponent?): BaseComponent {
        val result = BaseComponent()
        for (index in start.first until minOf(end.first + 1, pieces.size)) {
            val piece = pieces[index]
            val from = if (index == start.first) start.second else 0
            val text = glyphs(piece)
            val styled = WrapStyle.after(breakPiece, piece)
            val to = if (index == end.first) end.second else text.length
            if (from >= to) continue
            result += if (from == 0 && to == text.length) styled else styled.copy(message = text.substring(from, to)).also { if (from > 0) it.continuation = true }
        }
        return result
    }

    fun hoverWidth(guiWidth: Int): Int = max(guiWidth / 2, 200)

    fun labelTop(top: Int, bottom: Int): Int = (top + bottom - LINE_HEIGHT) / 2 + 1

    /** Left x of a label of [width] in the box from [left] to [right]: scrolled when it overflows, otherwise centered on [center]. */
    fun labelX(width: Int, left: Int, right: Int, center: Int, millis: Long): Int {
        val overflow = width - (right - left)
        if (overflow <= 0) return centered(center.coerceIn(left + width / 2, right - width / 2), width)
        val period = max(0.5 * overflow, 3.0)
        val time = millis / 1000.0
        val position = sin(PI / 2 * cos(2 * PI * time / period)) / 2 + 0.5
        return left - (position * overflow).toInt()
    }

    fun centered(x: Int, width: Int): Int = x - width / 2

    fun rightAligned(x: Int, width: Int): Int = x - width

    fun visualOrder(line: List<TextComponent>, rightToLeft: Boolean = false): List<TextComponent> = BidiUtil.visualPieces(line, rightToLeft)

    /** A plain string in visual order: shaped and reordered only in a right to left language, before its legacy codes are read */
    fun raw(text: String, rightToLeft: Boolean): ChatComponent = BidiUtil.merge(ChatComponent.of(BidiUtil.reorder(text, rightToLeft), ignoreJson = true))
}
