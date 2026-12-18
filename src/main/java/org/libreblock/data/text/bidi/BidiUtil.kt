/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.data.text.bidi

import com.ibm.icu.lang.UCharacter
import com.ibm.icu.text.ArabicShaping
import com.ibm.icu.text.ArabicShapingException
import com.ibm.icu.text.Bidi
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent

object BidiUtil {
    const val MAX_PIECES = 65536
    private const val SHAPING = ArabicShaping.LETTERS_SHAPE or ArabicShaping.LENGTH_GROW_SHRINK

    data class VisualChar<S>(val codePoint: Int, val style: S, val index: Int)

    fun shape(text: String): String? = try {
        ArabicShaping(SHAPING).shape(text)
    } catch (_: ArabicShapingException) {
        null
    }

    private fun MutableList<Int>.decompose(text: String) {
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (Character.isHighSurrogate(char) && index + 1 < text.length && Character.isLowSurrogate(text[index + 1])) {
                add(Character.toCodePoint(char, text[index + 1])); index += 2; continue
            }
            add(if (Character.isSurrogate(char)) 0xFFFD else char.code); index++
        }
    }

    /** Pieces in visual order, before the first language load */
    fun <S> logical(pieces: List<Pair<String, S>>): List<VisualChar<S>> {
        val output: MutableList<VisualChar<S>> = ArrayList()
        for ((text, style) in pieces.take(MAX_PIECES)) {
            var index = 0
            while (index < text.length) {
                val codePoint = text.codePointAt(index)
                output += VisualChar(if (Character.isSurrogate(text[index]) && Character.charCount(codePoint) == 1) 0xFFFD else codePoint, style, index)
                index += Character.charCount(codePoint)
            }
        }
        return output
    }

    private fun sameStyle(first: Any?, second: Any?): Boolean {
        if (first is TextComponent && second is TextComponent) return first.sameStyle(second)
        return first == second
    }

    private fun isAlef(char: Char) = char == '\u0622' || char == '\u0623' || char == '\u0625' || char == '\u0627'

    /**
     * Maps the per code unit [styles] of [logical] to the code units of its shaped form.
     * Shaping only shrinks the text by joining lam and a following alef into one ligature, which takes the lam's style.
     * Returns null if the shaped text does not line up with [logical].
     */
    private fun <S> shapedStyles(logical: String, shaped: String, styles: List<S>): List<S>? {
        if (shaped.length == logical.length) return styles
        val output: MutableList<S> = ArrayList(shaped.length)
        var index = 0
        for (char in shaped) {
            if (index >= logical.length) return null
            output += styles[index]
            index += if (char in '\uFEF5'..'\uFEFC' && logical[index] == '\u0644' && index + 1 < logical.length && isAlef(logical[index + 1])) 2 else 1
        }
        return if (index == logical.length) output else null
    }

    /** Shapes Arabic letters and reorders [pieces] into visual order, mirroring right to left runs */
    fun <S> visual(pieces: List<Pair<String, S>>, rightToLeft: Boolean): List<VisualChar<S>> {
        val output: MutableList<VisualChar<S>> = ArrayList()
        visual(pieces, rightToLeft) { char, _ -> output += char }
        return output
    }

    /** Like [visual], also telling whether each character is in a right to left run */
    fun <S> visual(pieces: List<Pair<String, S>>, rightToLeft: Boolean, output: (VisualChar<S>, Boolean) -> Unit) {
        val buffer = StringBuilder()
        val logicalStyles: MutableList<S> = ArrayList()
        val codePoints: MutableList<Int> = ArrayList()
        for ((text, style) in pieces.take(MAX_PIECES)) {
            codePoints.clear(); codePoints.decompose(text)
            for (codePoint in codePoints) {
                buffer.appendCodePoint(codePoint)
                repeat(Character.charCount(codePoint)) { logicalStyles += style }
            }
        }
        val logical = buffer.toString()
        var shaped = shape(logical) ?: logical
        val styles = shapedStyles(logical, shaped, logicalStyles) ?: logicalStyles.also { shaped = logical }
        val bidi = Bidi()
        bidi.reorderingMode = Bidi.REORDER_DEFAULT.toInt()
        bidi.setPara(shaped, if (rightToLeft) Bidi.LEVEL_DEFAULT_RTL else Bidi.LEVEL_DEFAULT_LTR, null)

        for (run in 0 until bidi.countRuns()) {
            val visual = bidi.getVisualRun(run)
            if (visual.length == 0) continue
            val subRuns: MutableList<IntRange> = ArrayList()
            var start = visual.start
            for (index in visual.start + 1 until visual.limit) {
                if (sameStyle(styles[index], styles[start])) continue
                subRuns += start until index; start = index
            }
            subRuns += start until visual.limit
            if (!visual.isOddRun) {
                for (range in subRuns) {
                    var index = range.first
                    while (index <= range.last) {
                        val codePoint = shaped.codePointAt(index)
                        output(VisualChar(codePoint, styles[range.first], index - range.first), false)
                        index += Character.charCount(codePoint)
                    }
                }
                continue
            }
            for (range in subRuns.asReversed()) {
                var index = range.last
                while (index >= range.first) {
                    var codePoint = shaped[index].code
                    if (Character.isLowSurrogate(shaped[index]) && index > range.first && Character.isHighSurrogate(shaped[index - 1])) {
                        index--; codePoint = shaped.codePointAt(index)
                    }
                    output(VisualChar(UCharacter.getMirror(codePoint), styles[range.first], index - range.first), true)
                    index--
                }
            }
        }
    }

    /** Shaping and reordering of a plain string, before legacy formatting codes are read */
    fun reorder(text: String, rightToLeft: Boolean): String {
        val shaped = shape(text) ?: text
        val bidi = Bidi()
        bidi.reorderingMode = Bidi.REORDER_DEFAULT.toInt()
        bidi.setPara(shaped, if (rightToLeft) Bidi.LEVEL_DEFAULT_RTL else Bidi.LEVEL_DEFAULT_LTR, null)
        return bidi.writeReordered(Bidi.DO_MIRRORING.toInt())
    }

    private fun needsBidi(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            when (Character.getDirectionality(codePoint)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC, Character.DIRECTIONALITY_ARABIC_NUMBER,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING, Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ISOLATE,
                Character.DIRECTIONALITY_FIRST_STRONG_ISOLATE -> return true
            }
            index += Character.charCount(codePoint)
        }
        return false
    }

    private fun ChatComponent.flatten(output: MutableList<Pair<String, TextComponent>>) {
        when (this) {
            is ObjectComponent -> output += ObjectComponent.PLACEHOLDER.toString() to this
            is TextComponent -> output += message to this
            is BaseComponent -> for (part in parts) part.flatten(output)
        }
    }

    /** [pieces] in visual order, split into pieces of one style and direction whose position indices start at 0 */
    fun visualPieces(pieces: List<TextComponent>, rightToLeft: Boolean): List<TextComponent> {
        val output: MutableList<TextComponent> = ArrayList()
        val builder = StringBuilder()
        var style: TextComponent? = null
        var reversed = false
        var ended = false
        fun push() {
            val previous = style ?: return
            output += if (previous is ObjectComponent) previous else VisualTextComponent(builder.toString(), previous.color, previous.formatting, previous.font, previous.clickEvent, previous.hoverEvent, previous.shadowColor, previous.insertion, reversed)
            builder.clear()
            style = null
        }
        visual(pieces.map { (if (it is ObjectComponent) ObjectComponent.PLACEHOLDER.toString() else it.message) to it }, rightToLeft) { char, rtl ->
            val currentStyle = style
            if (currentStyle == null || !sameStyle(char.style, currentStyle) || rtl != reversed || ended || (!rtl && char.index == 0)) push()
            if (style == null) style = char.style
            reversed = rtl
            ended = rtl && char.index == 0
            builder.appendCodePoint(char.codePoint)
        }
        push()
        return output
    }

    /** The component in visual order; text without right to left characters stays as it is in a left to right language */
    fun visual(text: ChatComponent, rightToLeft: Boolean): ChatComponent {
        if (text is EmptyComponent) return text
        val pieces: MutableList<Pair<String, TextComponent>> = ArrayList()
        text.flatten(pieces)
        if (pieces.all { it.second is VisualTextComponent || it.second is ObjectComponent }) return text
        if (!rightToLeft && pieces.none { needsBidi(it.first) }) return text
        return BaseComponent(visualPieces(pieces.map { it.second }, rightToLeft).toMutableList<ChatComponent>()).trim() ?: EmptyComponent
    }
}
