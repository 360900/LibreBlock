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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.PackLanguages
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.language.lang.LanguageData
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.manager.Language
import org.libreblock.data.language.translate.Translated
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.protocol.versions.Version
import org.libreblock.util.KUtil.toResourceLocation
import java.io.BufferedReader
import java.io.FileNotFoundException
import java.io.InputStreamReader

object LanguageUtil {
    const val FALLBACK_LANGUAGE = "en_us"


    fun String?.i18n(): Translated {
        val key = this.toResourceLocation()
        if (key.namespace == Namespaces.MINECRAFT) {
            return Translated(libreblock(key.path))
        }
        return Translated(key)
    }

    val PACK_META = ResourceLocation(Namespaces.MINECRAFT, "pack.mcmeta")

    /** Language code to display name, as listed in the assets' pack.mcmeta */
    fun AssetsManager.languages(): Map<String, String> {
        (this as? SessionAssetsManager)?.packs?.let { packs -> return packs.languages.mapValues { (_, info) -> "${info.name} (${info.region})" } }
        val languages = getOrNull(PACK_META)?.readJsonObject()?.get("language")?.unsafeCast<Map<String, Map<String, Any>>>() ?: return mapOf(FALLBACK_LANGUAGE to "English (US)")
        return languages.entries.associate { (code, meta) -> code.lowercase() to "${meta["name"]} (${meta["region"]})" }
    }

    fun loadJsonLanguage(json: JsonObject): LanguageData {
        val data: LanguageData = HashMap(json.size)

        for ((key, value) in json) {
            val path = ResourceLocation.of(key).path
            data[path] = value.toString().correctValue()
        }

        return data
    }

    fun loadLanguage(lines: BufferedReader): LanguageData {
        val data: LanguageData = HashMap()

        while (true) {
            val line = lines.readLine() ?: break
            if (line.isBlank() || line.startsWith("#")) {
                continue
            }
            val (key, value) = line.split('=', limit = 2)
            val path = ResourceLocation.of(key).path
            data[path] = value.correctValue()
        }
        return data
    }

    private fun String.correctValue(): String {
        return this.replace("\\n", "\n")
    }

    fun getFallbackTranslation(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean = false, vararg data: Any?): ChatComponent {
        if (data.isEmpty()) {
            return ChatComponent.of(key.toString(), null, parent, restricted)
        }
        return ChatComponent.of(key.toString() + "->" + data.contentToString(), null, parent, restricted)
    }

    fun loadLanguage(language: String, assetsManager: AssetsManager, json: Boolean, path: ResourceLocation): Translator? {
        val assets = assetsManager.getAllOrNull(ResourceLocation(path.namespace, path.path + language + if (json) ".json" else ".lang")) ?: return null
        if (assets.isEmpty()) return null
        val languages: MutableList<LanguageFile> = mutableListOf()

        for (asset in assets) {
            val data = if (json) loadJsonLanguage(asset.readJsonObject()) else loadLanguage(BufferedReader(InputStreamReader(asset, Charsets.UTF_8)))
            languages += LanguageFile(language, path.namespace, data)
        }

        if (languages.size == 1) {
            return languages.first()
        }

        return Language(languages.toTypedArray())
    }


    /** Translations from the selected packs (en_us, then [language] if listed); null if they can not be loaded */
    fun loadPacks(language: String, packs: PackStackAssetsManager): Translator? {
        val translations = try {
            PackLanguages.load(packs.stack, language, packs.languages)
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not load translations ($language): $error" }
            return null
        }
        return Language(translations.data.map { (namespace, data) -> LanguageFile(translations.codes.last(), namespace, HashMap(data)) }.toTypedArray())
    }

    fun load(language: String, version: Version?, assets: AssetsManager, path: ResourceLocation = ResourceLocation.of("lang/"), integrated: Boolean = true): Translator {
        val name = language.lowercase()
        val packs = (assets as? SessionAssetsManager)?.packs
        if (packs != null && version != null) {
            loadPacks(name, packs)?.let { return if (integrated) Language(arrayOf(it, IntegratedLanguage.LANGUAGE)) else it }
        }
        val json = version != null

        val translators: MutableList<Translator> = mutableListOf()


        if (name != FALLBACK_LANGUAGE) {
            try {
                loadLanguage(name, assets, json, path)?.let { translators += it }
            } catch (_: FileNotFoundException) {
            }
        }
        loadLanguage(FALLBACK_LANGUAGE, assets, json, path)?.let { translators += it }

        if (integrated) {
            translators += IntegratedLanguage.LANGUAGE
        }

        if (translators.size == 1) {
            return translators.first()
        }

        return Language(translators.toTypedArray())
    }


    fun ResourceLocation.translation(name: String): ResourceLocation {
        return ResourceLocation(this.namespace, "$name.$namespace.$path") // TODO: use name?
    }
}
