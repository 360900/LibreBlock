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

    /** Shapes Arabic letters and reorders [pieces] into visual order, mirroring right to left runs */
    fun <S> visual(pieces: List<Pair<String, S>>, rightToLeft: Boolean): List<VisualChar<S>> {
        val buffer = StringBuilder()
        val styles: MutableList<S> = ArrayList()
        val codePoints: MutableList<Int> = ArrayList()
        for ((text, style) in pieces.take(MAX_PIECES)) {
            codePoints.clear(); codePoints.decompose(text)
            for (codePoint in codePoints) {
                buffer.appendCodePoint(codePoint)
                repeat(Character.charCount(codePoint)) { styles += style }
            }
        }
        val shaped = shape(buffer.toString()) ?: buffer.toString()
        val bidi = Bidi()
        bidi.reorderingMode = Bidi.REORDER_DEFAULT.toInt()
        bidi.setPara(shaped, if (rightToLeft) Bidi.LEVEL_DEFAULT_RTL else Bidi.LEVEL_DEFAULT_LTR, null)

        val output: MutableList<VisualChar<S>> = ArrayList(shaped.length)
        for (run in 0 until bidi.countRuns()) {
            val visual = bidi.getVisualRun(run)
            if (visual.length == 0) continue
            val subRuns: MutableList<IntRange> = ArrayList()
            var start = visual.start
            for (index in visual.start + 1 until visual.limit) {
                if (styles[index] == styles[start]) continue
                subRuns += start until index; start = index
            }
            subRuns += start until visual.limit
            if (!visual.isOddRun) {
                for (range in subRuns) {
                    var index = range.first
                    while (index <= range.last) {
                        val codePoint = shaped.codePointAt(index)
                        output += VisualChar(codePoint, styles[range.first], index - range.first)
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
                    output += VisualChar(UCharacter.getMirror(codePoint), styles[range.first], index - range.first)
                    index--
                }
            }
        }
        return output
    }

    /** Shaping and reordering of a plain string, before legacy formatting codes are read */
    fun reorder(text: String, rightToLeft: Boolean): String {
        if (!rightToLeft) return text
        val shaped = shape(text) ?: return text
        val bidi = Bidi()
        bidi.reorderingMode = Bidi.REORDER_DEFAULT.toInt()
        bidi.setPara(shaped, Bidi.LEVEL_DEFAULT_RTL, null)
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
            is TextComponent -> output += message to this
            is BaseComponent -> for (part in parts) part.flatten(output)
        }
    }

    /** The component in visual order; text without right to left characters stays as it is in a left to right language */
    fun visual(text: ChatComponent, rightToLeft: Boolean): ChatComponent {
        if (text is EmptyComponent) return text
        val pieces: MutableList<Pair<String, TextComponent>> = ArrayList()
        text.flatten(pieces)
        if (pieces.all { it.second is VisualTextComponent }) return text
        if (!rightToLeft && pieces.none { needsBidi(it.first) }) return text

        val output = BaseComponent()
        val builder = StringBuilder()
        var style: TextComponent? = null
        fun push() {
            val previous = style ?: return
            output += VisualTextComponent(builder.toString(), previous.color, previous.formatting, previous.font, previous.clickEvent, previous.hoverEvent)
            builder.clear()
        }
        for (char in visual(pieces, rightToLeft)) {
            if (char.style !== style) push()
            style = char.style
            builder.appendCodePoint(char.codePoint)
        }
        push()
        return output.trim() ?: EmptyComponent
    }
}
