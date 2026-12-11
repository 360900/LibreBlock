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
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.protocol.protocol.ProtocolDefinition
import java.io.File
import java.text.CharacterIterator
import java.text.StringCharacterIterator

private typealias PartList = MutableList<ChatComponent>

object LegacyComponentReader {


    private fun PartList.push(sequence: SequenceBuilder, parent: TextComponent?, restricted: Boolean) {
        if (sequence.text.isEmpty()) return
        val first = size

        val split = sequence.text.split(' ')

        val text = StringBuilder()

        for ((index, part) in split.withIndex()) {
            val event = getClickEvent(part, restricted)
            if (event == null) {
                text.append(part)

                if (index < split.size - 1) {
                    text.append(" ") // space was lost in the split process
                }
                continue
            }
            if (text.isNotEmpty()) {
                // an url follows, push the previous part
                this += TextComponent(text, sequence.color, sequence.formatting.copy(), null, parent?.clickEvent, parent?.hoverEvent)
                text.clear()
            }

            this += TextComponent(part, sequence.color, sequence.formatting.copy(), null, parent?.clickEvent ?: event, parent?.hoverEvent)
        }
        if (text.isNotEmpty()) {
            // data that was not pushed yet
            this += TextComponent(text, sequence.color, sequence.formatting.copy(), null, parent?.clickEvent, parent?.hoverEvent)
        }

        for (index in first until size) this[index].unsafeCast<TextComponent>().apply { insertion = parent?.insertion; raw = ""; rawParent = parent }
        this[first].unsafeCast<TextComponent>().apply { raw = sequence.raw.toString(); rawParent = parent }
        sequence.reset()  // clear it up again for next usage
    }

    private fun getClickEvent(link: String, restricted: Boolean): ClickEvent? {
        for (protocol in URLProtocols.VALUES) {
            if (!link.startsWith(protocol.prefix)) {
                continue
            }
            if (protocol.restricted && restricted) {
                break
            }
            return if (protocol == URLProtocols.FILE) OpenFileClickEvent(File(link.removePrefix(protocol.prefix))) else OpenURLClickEvent(link.toURL())
        }
        return null
    }


    fun parse(parent: TextComponent? = null, legacy: String = "", restricted: Boolean = false): ChatComponent {
        val parts: PartList = mutableListOf()

        val sequence = SequenceBuilder(color = parent?.color, formatting = parent?.formatting?.copy() ?: FormattingCodes.set())

        val iterator = StringCharacterIterator(legacy)

        var char: Char
        while (true) {
            char = iterator.getAndNext()
            if (char == CharacterIterator.DONE) break

            if (char != ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX) {
                sequence.text.append(char)
                sequence.raw.append(char)
                continue
            }

            val formattingChar = iterator.getAndNext()
            val code = if (formattingChar == CharacterIterator.DONE) "$char" else "$char$formattingChar"

            val color = ChatColors.VALUES.getOrNull(Character.digit(formattingChar, 16))
            if (color != null) {
                parts.push(sequence, parent, restricted) // try push previous, because this is a color change
                sequence.color = color
                sequence.raw.append(code)
                continue
            }
            val formatting = FormattingCodes[formattingChar]
            if (formatting != null) {
                parts.push(sequence, parent, restricted) // try push previous, because this is a formatting change

                if (formatting != FormattingCodes.RESET) {
                    // a reset means resetting, this is done by the previous push
                    sequence.formatting += formatting
                }
                sequence.raw.append(code)
                continue
            }
            sequence.raw.append(code)
        }

        parts.push(sequence, parent, restricted)
        if (sequence.raw.isNotEmpty()) parts.lastOrNull()?.unsafeCast<TextComponent>()?.let { it.raw = (it.raw ?: it.message) + sequence.raw }

        return when {
            parts.isEmpty() -> EmptyComponent
            parts.size == 1 -> parts.first()
            else -> BaseComponent(parts)
        }
    }

    private fun StringCharacterIterator.getAndNext(): Char {
        val char = current()
        next()
        return char
    }

    private data class SequenceBuilder(
        var text: StringBuilder = StringBuilder(),
        val raw: StringBuilder = StringBuilder(),
        var color: RGBAColor? = null,
        var formatting: BitEnumSet<FormattingCodes> = FormattingCodes.set(),
    ) {

        fun reset() {
            text.clear()
            raw.clear()
            color = null
            formatting.clear()
        }
    }
}
