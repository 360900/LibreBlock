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


package org.libreblock.data.language.lang

import org.libreblock.data.language.LanguageUtil.rawKey
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import java.util.IllegalFormatException
import java.util.Locale

/**
 * The merged translations of a language stack (`en_us`, then the selected language)
 */
class GameLanguage(
    val data: Map<String, String>,
    override val rightToLeft: Boolean = false,
    override val preReload: Boolean = false,
) : Translator {

    override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
        if (key == null || key.namespace == Namespaces.LIBREBLOCK) return null
        val template = this.data[key.rawKey()] ?: return null
        return PlaceholderUtil.format(template, parent, restricted, *data)
    }

    override fun template(key: ResourceLocation?): String? {
        if (key == null || key.namespace == Namespaces.LIBREBLOCK) return null
        return data[key.rawKey()]
    }

    fun formatPlain(key: String, vararg data: Any?): String {
        val value = this.data[key] ?: key
        return try {
            String.format(Locale.ROOT, value, *data)
        } catch (_: IllegalFormatException) {
            "Format error: $value"
        }
    }
}
