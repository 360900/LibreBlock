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

package org.libreblock.gui.eros.window

import java.io.File
import java.util.Locale

/**
 * The texts of a report window, from the language files of LibreBlock. They are read without the language classes of the client, which may be what
 * failed. What a language lacks is English.
 */
class WindowTexts private constructor(private val texts: Map<String, String>, val rightToLeft: Boolean) {
    val all: Collection<String> get() = texts.values

    /** The text of [key], which is shown itself where even English lacks it. */
    operator fun get(key: String, vararg values: String): String {
        val text = texts[key] ?: key
        return PLACE.replace(text) { values.getOrNull(it.groupValues[1].toInt() - 1) ?: it.value }
    }

    companion object {
        private const val DEFAULT = "en_us"
        private const val PREFIX = "libreblock:"
        private const val OPTION = "lang:"
        private val PLACE = Regex("""%(\d)\${'$'}s""")
        private val LANGUAGE = Regex(""""([a-z_]+)"\s*:\s*\{[^{}]*"bidirectional"\s*:\s*(true|false)""")

        /** Codes of languages that Java names in another way, or that are written in more than one script. */
        private val OTHERS = mapOf("nb" to "no_no", "tl" to "fil_ph", "iw" to "he_il", "in" to "id_id", "ji" to "yi_de", "en" to DEFAULT, "sr" to "sr_sp", "zh" to "zh_cn")
        private val SCRIPTS = mapOf("sr_Latn" to "sr_cs", "be_Latn" to "be_latn", "zh_Hant" to "zh_tw")

        val ENGLISH by lazy { WindowTexts(read(DEFAULT), false) }

        private fun resource(path: String) = WindowTexts::class.java.getResourceAsStream(path)?.use { it.readBytes().decodeToString() }.orEmpty()

        private fun read(code: String): Map<String, String> {
            val texts = HashMap<String, String>()
            for (line in resource("/assets/libreblock/language/$code.lang").lineSequence()) {
                if (line.startsWith("${PREFIX}crash.")) texts[line.substringBefore('=').removePrefix(PREFIX)] = line.substringAfter('=')
            }
            return texts
        }

        /** All languages of the game, and whether they are written from right to left. */
        private fun languages() = LANGUAGE.findAll(resource("/assets_defaults/minecraft/pack.mcmeta")).associate { it.groupValues[1] to it.groupValues[2].toBoolean() }

        private fun of(code: String, languages: Map<String, Boolean>): WindowTexts {
            val rightToLeft = languages[code]
            if (rightToLeft == null || code == DEFAULT) return ENGLISH
            val own = read(code)
            return if (own.isEmpty()) ENGLISH else WindowTexts(ENGLISH.texts + own, rightToLeft)
        }

        /** The language chosen in the options of the client in [home], else that of the system. English where [readable] is false for one of its texts. */
        fun choose(home: File?, readable: (WindowTexts) -> Boolean) = choose(home, Locale.getDefault(), readable)

        internal fun choose(home: File?, locale: Locale, readable: (WindowTexts) -> Boolean): WindowTexts {
            val languages = languages()
            val texts = of(chosen(home) ?: system(locale, languages.keys), languages)
            return if (texts === ENGLISH || readable(texts)) texts else ENGLISH
        }

        /** Null without a choice so far. */
        internal fun chosen(home: File?): String? = try {
            home?.resolve("options.txt")?.useLines { lines -> lines.lastOrNull { it.startsWith(OPTION) } }?.removePrefix(OPTION)?.trim()?.lowercase()?.ifEmpty { null }
        } catch (_: Exception) {
            null
        }

        internal fun system(locale: Locale, codes: Set<String>): String {
            val language = locale.language
            SCRIPTS["${language}_${locale.script}"]?.let { return it }
            val exact = "${language}_${locale.country.lowercase()}"
            if (exact in codes) return exact
            if (exact == "zh_mo") return "zh_hk"
            OTHERS[language]?.let { return it }
            if (language.isEmpty()) return DEFAULT
            return codes.find { it == "${language}_$language" } ?: codes.sorted().find { it == language || it.startsWith("${language}_") } ?: DEFAULT
        }
    }
}
