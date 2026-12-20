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

package org.libreblock.data.chat

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.LegacyComponentReader
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.protocol.ProtocolDefinition
import java.util.*

/** Plain text rules of chat messages (spec ui/chat statements 4, 9, 17a and 26). */
object ChatText {
    const val MAX_LENGTH = 256
    private const val PREFIX = ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX
    private val COLOR_CODE = Regex("$PREFIX[0-9a-fA-Fk-oK-OrR]")
    private const val DEFAULT_FONT = "minecraft:default"

    /** The raw concatenated string, legacy codes kept. */
    fun raw(text: ChatComponent): String = text.plain

    fun usesCustomFont(text: ChatComponent): Boolean = when (text) {
        is BaseComponent -> text.parts.any { usesCustomFont(it) }
        is ObjectComponent -> true
        is TextComponent -> text.font.let { it != null && it.toString() != DEFAULT_FONT }
        else -> false
    }

    fun stripColors(text: String) = text.replace(COLOR_CODE, "")

    /** The text with every color and format code removed from its plain-text pieces (chat colors off). */
    fun withoutColors(text: ChatComponent): ChatComponent {
        if (text is TextComponent) return strip(text)
        if (text !is BaseComponent) return text
        val parts = mutableListOf<ChatComponent>()
        var replaced = false
        for (part in text.parts) {
            val raw = (part as? TextComponent)?.raw
            if (replaced && raw == "") continue
            replaced = raw != null && PREFIX in raw
            val stripped = withoutColors(part)
            if (part is TextComponent && stripped is BaseComponent) parts += stripped.parts else parts += stripped
        }
        return BaseComponent(parts)
    }

    /** The piece read again without its color codes; its first piece keeps the budget slot sharing of [text]. */
    private fun strip(text: TextComponent): ChatComponent {
        val raw = text.raw ?: return text
        if (PREFIX !in raw) return text
        val stripped = stripColors(raw)
        val result = LegacyComponentReader.parse(text.rawParent, stripped, restricted = true, links = false)
        if (result is TextComponent) result.raw = stripped
        val first = (if (result is BaseComponent) result.parts.firstOrNull() else result) as? TextComponent
        if (text.continuation) first?.continuation = true
        return result
    }

    /** Strips each section sign with the code unit after it and replaces lone surrogates (statement 9). */
    fun deformat(text: String): String {
        val stripped = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index]
            if (char == PREFIX) {
                index += 2
                continue
            }
            stripped.append(char)
            index++
        }
        for (i in stripped.indices) {
            val char = stripped[i]
            if (char.isHighSurrogate() && stripped.getOrNull(i + 1)?.isLowSurrogate() == true) continue
            if (char.isLowSurrogate() && stripped.getOrNull(i - 1)?.isHighSurrogate() == true) continue
            if (char.isSurrogate()) stripped[i] = '�'
        }
        return stripped.toString()
    }

    /** The text between the first `<` and the first `>` after it. */
    fun guessName(text: String): String? {
        val start = text.indexOf('<')
        if (start < 0) return null
        val end = text.indexOf('>', start + 1)
        if (end < 0) return null
        return text.substring(start + 1, end)
    }

    /** The shown content of a partially filtered message (statement 4h). */
    fun filtered(text: String, mask: BitSet, hover: ChatComponent): ChatComponent {
        if (mask.length() > text.length) throw IndexOutOfBoundsException("Filter mask bit ${mask.length() - 1} outside the message of length ${text.length}")
        val content = BaseComponent()
        var start = 0
        while (start < text.length) {
            val filtered = mask[start]
            var end = start + 1
            while (end < text.length && mask[end] == filtered) end++
            content += if (filtered) TextComponent("#".repeat(end - start)).color(ChatColors.DARK_GRAY).hoverEvent(TextHoverEvent(hover)) else TextComponent(text.substring(start, end))
            start = end
        }
        return content
    }

    /** Trims, collapses whitespace runs to one space and cuts to 256 code units (statement 26). */
    fun normalize(text: String): String {
        val output = StringBuilder(text.length)
        var space = false
        for (char in text) {
            if (Character.isWhitespace(char)) {
                space = true
                continue
            }
            if (space && output.isNotEmpty()) output.append(' ')
            space = false
            output.append(char)
        }
        return if (output.length > MAX_LENGTH) output.substring(0, MAX_LENGTH) else output.toString()
    }
}
