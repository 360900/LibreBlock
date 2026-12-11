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

class Language(
    val translators: Array<Translator>,
) : Translator {
    override val rightToLeft get() = translators.firstOrNull()?.rightToLeft ?: false
    override val preReload get() = translators.firstOrNull()?.preReload ?: false

    override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
        for (translator in translators) {
            return translator.translate(key, parent, restricted, *data) ?: continue
        }
        return null
    }

    override fun template(key: ResourceLocation?): String? {
        for (translator in translators) {
            return translator.template(key) ?: continue
        }
        return null
    }
}
