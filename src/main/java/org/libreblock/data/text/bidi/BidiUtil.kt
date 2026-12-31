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
import org.libreblock.data.text.TextVisit
import java.util.Collections
import java.util.IdentityHashMap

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

    /** The leading [pieces] that fit in [MAX_PIECES] visit budget slots; a continuation piece right after another piece takes no slot */
    private fun <S> bounded(pieces: List<Pair<String, S>>): List<Pair<String, S>> {
        var slots = 0
        for ((index, piece) in pieces.withIndex()) {
            val style = piece.second
            if (index > 0 && style is TextComponent && style.continuation) continue
            if (++slots > MAX_PIECES) return pieces.subList(0, index)
        }
        return pieces
    }

    /** Pieces in visual order, before the first language load */
    fun <S> logical(pieces: List<Pair<String, S>>): List<VisualChar<S>> {
        val output: MutableList<VisualChar<S>> = ArrayList()
        for ((text, style) in bounded(pieces)) {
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

    /** Whether [text] has a character that shaping or reordering might change in a left to right paragraph: anything but left to right letters, European numbers, marks and neutrals outside the Arabic blocks */
    internal fun needsBidi(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            // shaping rewrites Arabic marks and presentation forms even without a right to left letter
            if (codePoint in 0x0600..0x08FF || codePoint in 0xFB50..0xFEFF) return true
            when (Character.getDirectionality(codePoint)) {
                Character.DIRECTIONALITY_LEFT_TO_RIGHT,
                Character.DIRECTIONALITY_EUROPEAN_NUMBER,
                Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR,
                Character.DIRECTIONALITY_EUROPEAN_NUMBER_TERMINATOR,
                Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR,
                Character.DIRECTIONALITY_NONSPACING_MARK,
                Character.DIRECTIONALITY_BOUNDARY_NEUTRAL,
                Character.DIRECTIONALITY_WHITESPACE,
                Character.DIRECTIONALITY_OTHER_NEUTRALS,
                Character.DIRECTIONALITY_SEGMENT_SEPARATOR,
                Character.DIRECTIONALITY_PARAGRAPH_SEPARATOR -> Unit
                else -> return true
            }
            index += Character.charCount(codePoint)
        }
        return false
    }

    /** [visual] of left to right [pieces] that need no reordering: characters in order, their index counting from the start of each run of one style */
    internal fun <S> visualLogical(pieces: List<Pair<String, S>>, output: (VisualChar<S>, Boolean) -> Unit) {
        var runStyle: S? = null
        var started = false
        var offset = 0
        for ((text, style) in pieces) {
            var index = 0
            while (index < text.length) {
                val char = text[index]
                val codePoint: Int
                val count: Int
                if (Character.isHighSurrogate(char) && index + 1 < text.length && Character.isLowSurrogate(text[index + 1])) {
                    codePoint = Character.toCodePoint(char, text[index + 1])
                    count = 2
                } else if (Character.isSurrogate(char)) {
                    codePoint = 0xFFFD
                    count = 1
                } else {
                    codePoint = char.code
                    count = 1
                }
                if (!started || !sameStyle(style, runStyle)) {
                    started = true
                    runStyle = style
                    offset = 0
                }
                output(VisualChar(codePoint, runStyle as S, offset), false)
                offset += count
                index += count
            }
        }
    }

    /** Shapes Arabic letters and reorders [pieces] into visual order, mirroring right to left runs */
    fun <S> visual(pieces: List<Pair<String, S>>, rightToLeft: Boolean): List<VisualChar<S>> {
        val output: MutableList<VisualChar<S>> = ArrayList()
        visual(pieces, rightToLeft) { char, _ -> output += char }
        return output
    }

    /** Like [visual], also telling whether each character is in a right to left run */
    fun <S> visual(pieces: List<Pair<String, S>>, rightToLeft: Boolean, output: (VisualChar<S>, Boolean) -> Unit) {
        val visible = bounded(pieces)
        if (!rightToLeft && visible.none { needsBidi(it.first) }) visualLogical(visible, output) else visualBidi(visible, rightToLeft, output)
    }

    /** The full shaping and reordering pass of [visual] over [pieces] that already fit the visit budget */
    internal fun <S> visualBidi(visible: List<Pair<String, S>>, rightToLeft: Boolean, output: (VisualChar<S>, Boolean) -> Unit) {
        val buffer = StringBuilder()
        val styles: MutableList<S> = ArrayList()
        val codePoints: MutableList<Int> = ArrayList()
        for ((text, style) in visible) {
            codePoints.clear(); codePoints.decompose(text)
            for (codePoint in codePoints) {
                buffer.appendCodePoint(codePoint)
                repeat(Character.charCount(codePoint)) { styles += style }
            }
        }
        val text = buffer.toString()
        val shaped = shape(text) ?: text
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
                        val char = shaped[index]
                        val codePoint = when {
                            Character.isHighSurrogate(char) && index < range.last && Character.isLowSurrogate(shaped[index + 1]) -> Character.toCodePoint(char, shaped[index + 1])
                            Character.isSurrogate(char) -> 0xFFFD
                            else -> char.code
                        }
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
                    } else if (Character.isSurrogate(shaped[index])) {
                        codePoint = 0xFFFD
                    }
                    output(VisualChar(UCharacter.getMirror(codePoint), styles[range.first], index - range.first), true)
                    index--
                }
            }
        }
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

    /** [text] in order with neighbouring pieces of the same style merged; it uses no more visit budget slots than [text] */
    fun merge(text: ChatComponent): ChatComponent {
        if (text is EmptyComponent) return text
        val output: MutableList<TextComponent> = ArrayList()
        val builder = StringBuilder()
        val raw = StringBuilder()
        var style: TextComponent? = null
        fun push() {
            val previous = style ?: return
            output += if (previous is ObjectComponent) previous else previous.copy(message = builder.toString()).also {
                it.raw = raw.toString()
                it.continuation = previous.continuation
            }
            builder.clear()
            raw.clear()
            style = null
        }
        for (piece in TextVisit.styledPieces(text)) {
            val current = style
            if (current != null && !sameStyle(piece, current)) push()
            if (style == null) style = piece
            builder.append(if (piece is ObjectComponent) ObjectComponent.PLACEHOLDER.toString() else piece.message)
            raw.append(piece.raw ?: piece.message)
        }
        push()
        return when {
            output.isEmpty() -> EmptyComponent
            output.size == 1 -> output[0]
            else -> BaseComponent(output.toMutableList<ChatComponent>())
        }
    }

    /** [pieces] in visual order, split into pieces of one style and direction whose position indices start at 0; they use no more visit budget slots than [pieces] */
    fun visualPieces(pieces: List<TextComponent>, rightToLeft: Boolean): List<TextComponent> {
        val output: MutableList<TextComponent> = ArrayList()
        val sources: MutableList<TextComponent> = ArrayList()
        val builder = StringBuilder()
        var style: TextComponent? = null
        var reversed = false
        var ended = false
        fun push() {
            val previous = style ?: return
            output += if (previous is ObjectComponent) previous else VisualTextComponent(builder.toString(), previous.color, previous.formatting, previous.font, previous.clickEvent, previous.hoverEvent, previous.shadowColor, previous.insertion, reversed).also { it.cleared = previous.cleared }
            sources += previous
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
        // The first piece made from a counted source takes its slot, moved to the first piece so that no continuation leads
        val seen: MutableSet<TextComponent> = Collections.newSetFromMap(IdentityHashMap())
        val counted = BooleanArray(output.size) { !sources[it].continuation && seen.add(sources[it]) }
        if (output.isNotEmpty() && !counted[0]) counted.indices.firstOrNull { counted[it] && output[it] !is ObjectComponent }?.let { counted[it] = false; counted[0] = true }
        for ((index, piece) in output.withIndex()) if (!counted[index] && piece !is ObjectComponent) piece.continuation = true
        return output
    }

    /** The component in visual order */
    fun visual(text: ChatComponent, rightToLeft: Boolean): ChatComponent {
        if (text is EmptyComponent) return text
        val pieces = TextVisit.styledPieces(text)
        // sprites alone do not tell; an ordinary piece ends the look at once
        if (pieces.firstOrNull { it !is ObjectComponent } is VisualTextComponent && pieces.all { it is VisualTextComponent || it is ObjectComponent }) return text
        return BaseComponent(visualPieces(pieces, rightToLeft).toMutableList<ChatComponent>()).trim() ?: EmptyComponent
    }
}
