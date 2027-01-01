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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object IntegratedLanguage {
    val LANGUAGE = LanguageManager()

    private const val OWN_PATH = "language/"
    val englishOwn: Translator by lazy {
        val code = LanguageUtil.FALLBACK_LANGUAGE
        val path = "/assets/${Namespaces.LIBREBLOCK}/$OWN_PATH$code.lang"
        val texts = checkNotNull(IntegratedLanguage::class.java.getResourceAsStream(path)).bufferedReader().use(LanguageUtil::loadLanguage)
        LanguageFile(code, Namespaces.LIBREBLOCK, texts)
    }

    /** LibreBlock's own texts without its bundled game strings, behind a game language that holds those. */
    val OWN = object : Translator {
        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = if (key?.namespace == Namespaces.MINECRAFT) null else LANGUAGE.translate(key, parent, restricted, *data)
        override fun template(key: ResourceLocation?) = if (key?.namespace == Namespaces.MINECRAFT) null else LANGUAGE.template(key)
    }

    /** Resolves a LibreBlock label now, including before the selected language is loaded. */
    fun ownText(path: String, vararg data: Any?) = libreblock(path).let { key ->
        OWN.translate(key, null, false, *data) ?: englishOwn.forceTranslate(key, *data)
    }

    private val englishGame by lazy { checkNotNull(defaults(LanguageUtil.FALLBACK_LANGUAGE)) }

    /** A game text without places for the system's own windows, also before the selected language is loaded. */
    fun gameText(path: String): String = minecraft(path).let { LANGUAGE.template(it) ?: englishGame.template(it) ?: path }

    fun load(name: String) {
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loading language files (${name})" }
        val language = LanguageUtil.load(name, null, IntegratedAssets.DEFAULT, libreblock(OWN_PATH), integrated = false)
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
