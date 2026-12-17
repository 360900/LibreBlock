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

package org.libreblock.data.language.manager

import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent

class LanguageManager(
    val translators: MutableMap<String, Translator> = mutableMapOf(),
) : Translator {
    override val dynamic: Boolean get() = true

    override fun identity(key: ResourceLocation?): Any? = key?.let { translators[it.namespace]?.identity(it) } ?: this

    override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
        if (key == null) return null

        return translators[key.namespace]?.translate(key, parent, restricted, *data)
    }

    override fun template(key: ResourceLocation?): String? {
        if (key == null) return null
        return translators[key.namespace]?.template(key)
    }
}
