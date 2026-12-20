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
package org.libreblock.data.text

import com.fasterxml.jackson.core.JacksonException
import com.fasterxml.jackson.databind.DeserializationFeature
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.translate.Translatable
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.TextFormattable
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.eros.util.JavaFXUtil.text
import org.libreblock.util.json.Jackson
import javafx.scene.text.TextFlow

/**
 * Chat components are generally mutable while creating. Once you use it somewhere it is considered as non-mutable.
 */
interface ChatComponent {
    /**
     * @return Returns the message formatted with ANSI Formatting codes
     */
    val ansi: String

    /**
     * @return Returns the message formatted with minecraft formatting codes (§)
     */
    val legacy: String

    /**
     * @return Returns the unformatted message
     */
    val message: String

    /**
     * The unstyled plain text extraction used for copying, narration and string conversion: every piece in order with its legacy codes kept as raw characters,
     * an object as its fallback text, cut at 1048576 UTF-16 units (data/nbt-text-components statements 6 to 8). [message] is the styled extraction without the codes.
     */
    val plain: String get() = message


    fun toJson(): Any
    fun toNbt(): Any

    val textFlow: TextFlow
        get() {
            val textFlow = TextFlow()
            textFlow.text = this
            return textFlow
        }

    /**
     * @return The current text component at a specific pointer (char offset)
     */
    fun getTextAt(pointer: Int): TextComponent

    /**
     * The length in chars
     */
    val length: Int


    fun cut(length: Int)
    fun copy(): ChatComponent

    fun trim(): ChatComponent?


    fun strikethrough(): ChatComponent
    fun obfuscate(): ChatComponent
    fun bold(): ChatComponent
    fun underline(): ChatComponent
    fun italic(): ChatComponent
    fun setFallbackColor(color: RGBAColor): ChatComponent
    fun setFallbackColor(color: RGBColor) = setFallbackColor(color.rgba())


    companion object {
        val EMPTY: ChatComponent = EmptyComponent

        fun of(component: ChatComponent) = component
        fun of(component: TextFormattable) = component.toText()


        @JvmOverloads
        fun of(raw: Any? = null, translator: Translator? = null, parent: TextComponent? = null, ignoreJson: Boolean = false, restricted: Boolean = false): ChatComponent {
            if (raw == null) return EMPTY
            if (raw is ChatComponent) return raw
            if (raw is TextFormattable) return of(raw.toText())
            if (raw is Translatable && raw !is ResourceLocation) {
                return (translator ?: IntegratedLanguage.LANGUAGE).forceTranslate(raw.translationKey, parent, restricted = restricted)
            }

            when (raw) {
                is Map<*, *>, is List<*> -> return ofTree(raw, translator, parent, restricted)
            }
            return of(raw.toString(), translator, parent, ignoreJson, restricted)
        }

        @JvmOverloads
        fun of(string: String, translator: Translator? = null, parent: TextComponent? = null, ignoreJson: Boolean = false, restricted: Boolean = false): ChatComponent {
            if (string.isEmpty()) return EMPTY

            if (!ignoreJson) json(string)?.let { return ofJson(it, translator, parent, restricted) }

            // restricted strings come from the network: their text never gains link click events
            return LegacyComponentReader.parse(parent, string, restricted, links = !restricted).trim() ?: EmptyComponent
        }

        /** The JSON value of [string] when it is a JSON text component: an object, array or string after leading whitespace, else null */
        fun json(string: String): Any? {
            val first = string.codePoints().filter { !Character.isWhitespace(it) }.findFirst()
            if (!first.isPresent || (first.asInt != '{'.code && first.asInt != '['.code && first.asInt != '"'.code)) return null
            return try {
                Jackson.MAPPER.readerFor(Any::class.java).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readValue<Any?>(string)
            } catch (ignored: JacksonException) {
                null
            }
        }

        /** The text component of a value [json] parsed from a string */
        fun ofJson(json: Any, translator: Translator? = null, parent: TextComponent? = null, restricted: Boolean = false): ChatComponent {
            return of(json, translator, parent, ignoreJson = true, restricted = restricted).trim() ?: EmptyComponent
        }

        /** A plain text piece: legacy codes apply within it, starting from and resetting to [parent]. Empty text emits no piece. */
        fun plain(text: String, parent: TextComponent?, restricted: Boolean): ChatComponent {
            if (text.isEmpty()) return EMPTY
            return LegacyComponentReader.parse(parent, text, restricted, links = false).trim() ?: EMPTY
        }

        /** A text component tree node: strings are plain text, lists are a component followed by its siblings. */
        fun ofTree(raw: Any?, translator: Translator?, parent: TextComponent?, restricted: Boolean): ChatComponent = when (raw) {
            null -> EMPTY
            is String -> plain(raw, parent, restricted)
            is Map<*, *> -> {
                if (raw.size == 1 && raw.containsKey("")) ofTree(raw[""], translator, parent, restricted) // nbt wraps mixed list entries
                else BaseComponent(translator, parent, raw.unsafeCast(), restricted).trim() ?: EMPTY
            }

            is List<*> -> listNode(raw)?.let { ofTree(it, translator, parent, restricted) } ?: EMPTY

            is Number, is Boolean -> plain(raw.toString(), parent, restricted)
            else -> of(raw, translator, parent, restricted = restricted)
        }

        /** A list as one component: its first entry, itself a list again when nested, with the other entries appended to its siblings; null when empty. */
        private fun listNode(raw: List<*>): Map<*, *>? {
            val first = raw.firstOrNull()?.let { if (it is Map<*, *> && it.size == 1 && it.containsKey("")) it[""] else it } ?: return null
            val head = when (first) {
                is Map<*, *> -> first
                is List<*> -> listNode(first) ?: return null
                else -> mapOf("text" to first.toString())
            }
            return head + ("extra" to ((head["extra"] as? List<*> ?: emptyList<Any>()) + raw.subList(1, raw.size)))
        }

        fun String.chat(): ChatComponent {
            return of(this)
        }
    }
}
