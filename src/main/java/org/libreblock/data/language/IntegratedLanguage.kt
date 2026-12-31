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

package org.libreblock.data.language

import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object IntegratedLanguage {
    val LANGUAGE = LanguageManager()

    /** LibreBlock's own texts without its bundled game strings, behind a game language that holds those. */
    val OWN = object : Translator {
        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = if (key?.namespace == Namespaces.MINECRAFT) null else LANGUAGE.translate(key, parent, restricted, *data)
        override fun template(key: ResourceLocation?) = if (key?.namespace == Namespaces.MINECRAFT) null else LANGUAGE.template(key)
    }


    fun load(name: String) {
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loading language files (${name})" }
        val language = LanguageUtil.load(name, null, IntegratedAssets.DEFAULT, libreblock("language/"), integrated = false)
        LANGUAGE.translators[Namespaces.LIBREBLOCK] = language
        defaults(name.lowercase())?.let { LANGUAGE.translators[Namespaces.MINECRAFT] = it }
    }

    /** LibreBlock's bundled game strings, for screens shown without a session. */
    private fun defaults(name: String): LanguageFile? {
        for (code in listOf(name, LanguageUtil.FALLBACK_LANGUAGE)) {
            val stream = IntegratedLanguage::class.java.getResourceAsStream("/assets_defaults/minecraft/lang/$code.json") ?: continue
            return LanguageFile(code, Namespaces.MINECRAFT, LanguageUtil.loadJsonLanguage(stream.readJsonObject()).also(GameRuleNames::add))
        }
        return null
    }
}
