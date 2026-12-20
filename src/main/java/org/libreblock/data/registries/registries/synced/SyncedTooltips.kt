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

package org.libreblock.data.registries.registries.synced

import org.libreblock.data.language.translate.Translator
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponentDecoder

/** The armor trim tooltip lines (data/synced-registries, 5.10). */
object SyncedTooltips {
    private val STYLE = arrayOf("color", "shadow_color", "bold", "italic", "underlined", "strikethrough", "obfuscated", "click_event", "hover_event", "insertion", "font")

    fun trim(material: Map<*, *>, pattern: Map<*, *>, translator: Translator?): List<ChatComponent> {
        val materialText = text(material["description"])
        val patternText = text(pattern["description"]) + materialText.filter { (key, value) -> key in STYLE && value != null }
        return listOf(
            ChatComponent.of(mapOf("translate" to "item.minecraft.smithing_template.upgrade", "color" to "gray"), translator),
            BaseComponent(" ", ChatComponent.of(patternText, translator)),
            BaseComponent(" ", ChatComponent.of(materialText, translator)),
        )
    }

    private fun text(value: Any?): Map<Any?, Any?> = when (value) {
        is Map<*, *> -> LinkedHashMap(value)
        is List<*> -> text(TextComponentDecoder.decode(value))
        else -> linkedMapOf("text" to value.toString())
    }
}
