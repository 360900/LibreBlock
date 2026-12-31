/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.text

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.enums.BitEnumSet
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.protocol.protocol.ProtocolDefinition
import java.io.File

private typealias PartList = MutableList<ChatComponent>

object LegacyComponentReader {


    private fun PartList.push(sequence: SequenceBuilder, parent: TextComponent?, restricted: Boolean, links: Boolean) {
        if (sequence.text.isEmpty()) return
        val first = size

        val split = if (links) sequence.text.split(' ') else listOf(sequence.text.toString())

        val text = StringBuilder()

        for ((index, part) in split.withIndex()) {
            val event = if (links) getClickEvent(part, restricted) else null
            if (event == null) {
                text.append(part)

                if (index < split.size - 1) {
                    text.append(" ") // space was lost in the split process
                }
                continue
            }
            if (text.isNotEmpty()) {
                // an url follows, push the previous part
                this += sequence.component(text, parent, parent?.clickEvent)
                text.clear()
            }

            this += sequence.component(part, parent, parent?.clickEvent ?: event)
        }
        if (text.isNotEmpty()) {
            // data that was not pushed yet
            this += sequence.component(text, parent, parent?.clickEvent)
        }

        for (index in first until size) this[index].unsafeCast<TextComponent>().apply { raw = ""; rawParent = parent }
        this[first].unsafeCast<TextComponent>().apply { raw = sequence.raw.toString(); rawParent = parent }
        sequence.text.clear()
        sequence.raw.clear()
    }

    private fun getClickEvent(link: String, restricted: Boolean): ClickEvent? {
        for (protocol in URLProtocols.VALUES) {
            if (!link.startsWith(protocol.prefix)) {
                continue
            }
            if (protocol.restricted && restricted) {
                break
            }
            return if (protocol == URLProtocols.FILE) OpenFileClickEvent(File(link.removePrefix(protocol.prefix))) else OpenURLClickEvent(link)
        }
        return null
    }


    /**
     * Applies legacy formatting codes; the reset code restores [parent], the style of the piece.
     * A color code also clears every formatting flag, a code at the end of the text is dropped and unknown codes are ignored.
     */
    fun parse(parent: TextComponent? = null, legacy: String = "", restricted: Boolean = false, links: Boolean = true): ChatComponent {
        val parts: PartList = mutableListOf()

        val sequence = SequenceBuilder(color = parent?.color, formatting = parent?.formatting?.copy() ?: FormattingCodes.set(), cleared = parent?.cleared ?: 0)

        var index = 0
        while (index < legacy.length) {
            val char = legacy[index++]
            if (char != ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX) {
                sequence.text.append(char)
                sequence.raw.append(char)
                continue
            }
            if (index >= legacy.length) {
                sequence.raw.append(char)
                break
            }
            val next = legacy[index++]
            val rawCode = "$char$next"
            val code = Character.toLowerCase(next)

            val color = COLORS.indexOf(code)
            if (color >= 0) {
                parts.push(sequence, parent, restricted, links)
                sequence.color = ChatColors[color]
                sequence.formatting.clear()
                sequence.cleared = TextComponent.ALL_CLEARED
                sequence.wrapColor = sequence.color
                sequence.wrapFormatting.clear()
                sequence.raw.append(rawCode)
                continue
            }
            val formatting = FormattingCodes[code]
            if (formatting != null) {
                parts.push(sequence, parent, restricted, links)
                if (formatting == FormattingCodes.RESET) {
                    sequence.color = parent?.color
                    sequence.formatting = parent?.formatting?.copy() ?: FormattingCodes.set()
                    sequence.cleared = parent?.cleared ?: 0
                    sequence.resets++
                    sequence.wrapColor = null
                    sequence.wrapFormatting.clear()
                } else {
                    sequence.formatting += formatting
                    sequence.wrapFormatting += formatting
                }
                sequence.raw.append(rawCode)
                continue
            }
            sequence.raw.append(rawCode)
        }

        parts.push(sequence, parent, restricted, links)
        if (sequence.raw.isNotEmpty()) {
            if (parts.isEmpty()) parts += sequence.component("", parent, parent?.clickEvent).apply { rawParent = parent }
            parts.last().unsafeCast<TextComponent>().let { it.raw = (it.raw ?: it.message) + sequence.raw }
        }

        if (sequence.resets == 0) for (part in parts) part.unsafeCast<TextComponent>().wrap = null
        for (index in 1 until parts.size) parts[index].unsafeCast<TextComponent>().continuation = true
        return when {
            parts.isEmpty() -> EmptyComponent
            parts.size == 1 -> parts.first()
            else -> BaseComponent(parts)
        }
    }

    /** Removes the codes `0`-`9`, `a`-`f`, `k`-`o` and `r` (ASCII, any case) when chat colors are off. */
    fun strip(text: String) = STRIP.replace(text, "")

    private data class SequenceBuilder(
        var text: StringBuilder = StringBuilder(),
        val raw: StringBuilder = StringBuilder(),
        var color: RGBAColor? = null,
        var formatting: BitEnumSet<FormattingCodes> = FormattingCodes.set(),
        var cleared: Int = 0,
        var resets: Int = 0,
        var wrapColor: RGBAColor? = null,
        val wrapFormatting: BitEnumSet<FormattingCodes> = FormattingCodes.set(),
    ) {
        private val source = Any()

        fun component(text: Any, parent: TextComponent?, click: ClickEvent?): TextComponent {
            val link = click?.takeIf { it !== parent?.clickEvent }
            return TextComponent(text, color, formatting.copy(), parent?.font, click, parent?.hoverEvent, parent?.shadowColor, parent?.insertion).also {
                it.argument = parent?.argument
                it.cleared = cleared
                it.wrap = WrapStyle(source, resets, wrapColor, wrapFormatting.copy(), link)
            }
        }
    }

    private const val COLORS = "0123456789abcdef"
    private val STRIP = Regex("\u00A7[0-9a-fA-Fk-oK-OrR]")
}
