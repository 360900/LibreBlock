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

package org.libreblock.commands.arguments

import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent

class CommandSyntaxError(
    val key: String,
    val args: List<Any> = emptyList(),
    val input: String? = null,
    val position: Int = -1,
    val customMessage: ChatComponent? = null,
) : Exception(formatPlain(key, args, input, position, customMessage)) {

    val hasPosition: Boolean get() = input != null && position >= 0

    fun contextSnippet(): String? {
        val text = input ?: return null
        if (position < 0) return null
        val end = minOf(text.length, position)
        val out = StringBuilder()
        if (end > CONTEXT_AMOUNT) out.append("...")
        out.append(text, maxOf(0, end - CONTEXT_AMOUNT), end)
        out.append("<--[HERE]")
        return out.toString()
    }

    fun toComponent(translator: Translator? = null): ChatComponent {
        val raw = customMessage ?: translate(translator, key, args)
        val context = contextSnippet() ?: return raw
        return translate(translator, PARSE_ERROR_KEY, listOf(raw, position, context))
    }

    companion object {
        const val CONTEXT_AMOUNT = 10
        const val PARSE_ERROR_KEY = "command.context.parse_error"

        fun at(reader: BrigadierReader, key: String, vararg args: Any): CommandSyntaxError =
            CommandSyntaxError(key, args.toList(), reader.input, reader.cursor)

        fun at(input: String, position: Int, key: String, vararg args: Any): CommandSyntaxError =
            CommandSyntaxError(key, args.toList(), input, position)

        fun withoutPosition(key: String, vararg args: Any): CommandSyntaxError =
            CommandSyntaxError(key, args.toList())

        fun resetAndThrow(reader: BrigadierReader, position: Int, key: String, vararg args: Any): Nothing {
            reader.cursor = position
            throw at(reader, key, *args)
        }

        private fun translate(translator: Translator?, key: String, args: List<Any>): ChatComponent {
            if (translator != null) {
                return translator.forceTranslate(minecraft(key), *args.toTypedArray())
            }
            return LanguageUtil.getFallbackTranslation(minecraft(key), null, false, *args.toTypedArray())
        }

        private fun formatPlain(key: String, args: List<Any>, input: String?, position: Int, custom: ChatComponent?): String {
            val base = custom?.message ?: if (args.isEmpty()) key else "$key(${args.joinToString(", ")})"
            if (input == null || position < 0) return base
            val end = minOf(input.length, position)
            val snippet = buildString {
                if (end > CONTEXT_AMOUNT) append("...")
                append(input, maxOf(0, end - CONTEXT_AMOUNT), end)
                append("<--[HERE]")
            }
            return "$base at position $position: $snippet"
        }
    }
}
