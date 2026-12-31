/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.chat

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.asJsonList
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextComponent.Companion.flag
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.data.text.events.click.ClickEvents
import org.libreblock.data.text.events.hover.HoverEvents
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors.toColor
import org.libreblock.util.KUtil.toResourceLocation

/** A chat decoration (spec protocol/secure-chat statement 34). */
data class TypeProperties(
    val translationKey: String,
    val parameters: List<ChatParameter>,
    val style: Map<String, Any>,
) {

    fun formatParameters(parameters: Map<ChatParameter, ChatComponent>): Array<ChatComponent> {
        val style = style()
        return Array(this.parameters.size) { parameters[this.parameters[it]]?.let { argument -> style?.let { argument.copy().inherit(it) } ?: argument } ?: TextComponent("") }
    }

    /** The decoration's style as a parent text, null when it is empty (spec ui/chat statement 2). */
    fun style(): TextComponent? {
        if (style.isEmpty()) return null
        val parent = TextComponent("", color = style["color"]?.toString()?.toColor(), font = style["font"]?.toString()?.toResourceLocation())
        for (code in FORMATTING) {
            val value = style[code.json]?.toBoolean() ?: continue
            if (value) parent.formatting += code else parent.cleared = parent.cleared or code.flag
        }
        parent.insertion = style["insertion"]?.toString()
        parent.shadowColor = style["shadow_color"]?.let { TextComponentDecoder.shadowColor(it) }
        parent.clickEvent = style["click_event"]?.let { ClickEvents.build(it.toJsonObject() ?: throw IllegalArgumentException("Invalid click event"), false) ?: throw IllegalArgumentException("Unknown click event action") }
        parent.hoverEvent = style["hover_event"]?.let { HoverEvents.build(it.toJsonObject() ?: throw IllegalArgumentException("Invalid hover event"), false) ?: throw IllegalArgumentException("Unknown hover event action") }
        return parent
    }

    /** The translatable text of this decoration with its arguments in list order (spec ui/chat statement 2). */
    fun decorate(translator: Translator, parameters: Map<ChatParameter, ChatComponent>): ChatComponent {
        return translator.forceTranslate(translationKey.toResourceLocation(), style(), restricted = true, fallback = translationKey, data = formatParameters(parameters))
    }

    fun decorate(translator: Translator, sender: ChatComponent, target: ChatComponent?, content: ChatComponent) = decorate(translator, mapOf(ChatParameter.SENDER to sender, ChatParameter.TARGET to (target ?: TextComponent("")), ChatParameter.CONTENT to content))

    companion object {
        private val FORMATTING = arrayOf(FormattingCodes.BOLD, FormattingCodes.ITALIC, FormattingCodes.UNDERLINED, FormattingCodes.STRIKETHROUGH, FormattingCodes.OBFUSCATED)

        private fun ChatComponent.inherit(parent: TextComponent): ChatComponent {
            when (this) {
                is TextComponent -> {
                    if (color == null) color = parent.color
                    if (font == null) font = parent.font
                    if (insertion == null) insertion = parent.insertion
                    if (shadowColor == null) shadowColor = parent.shadowColor
                    if (clickEvent == null) clickEvent = parent.clickEvent
                    if (hoverEvent == null) hoverEvent = parent.hoverEvent
                    for (code in parent.formatting) if (cleared and code.flag == 0) formatting += code
                    cleared = cleared or parent.cleared
                }
                is BaseComponent -> parts.forEach { it.inherit(parent) }
            }
            return this
        }

        fun deserialize(data: JsonObject): TypeProperties {
            val decoration = data["decoration"]?.toJsonObject() ?: data

            val key = decoration["translation_key"]?.toString() ?: "%s"
            var parameters: List<ChatParameter> = emptyList()

            decoration["parameters"]?.asJsonList()?.let {
                val list: MutableList<ChatParameter> = mutableListOf()
                for (entry in it) {
                    list += ChatParameter[entry.toString()]
                }
                parameters = list
            }
            val style = decoration["style"]?.asJsonObject() ?: emptyMap()

            return TypeProperties(key, parameters, style)
        }
    }
}
