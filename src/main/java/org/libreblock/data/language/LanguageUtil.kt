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

import com.fasterxml.jackson.core.JsonToken
import de.bixilon.kutil.json.JsonObject
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.minecraft.JarAssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.lang.LanguageData
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.lang.LanguageInfo
import org.libreblock.data.language.lang.MissingTranslationsException
import org.libreblock.data.language.manager.Language
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translated
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.protocol.versions.Version
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.BufferedReader
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStreamReader
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap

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

    val ENGLISH = LanguageInfo("English", "US")
    private val ENGLISH_FILE = ResourceLocation(Namespaces.MINECRAFT, "lang/$FALLBACK_LANGUAGE.json")
    private val DEPRECATED = ResourceLocation(Namespaces.MINECRAFT, "lang/deprecated.json")
    private val FORMAT = Regex("%(\\d+\\$)?[\\d.]*[df]")
    private val NON_REPLACEABLE = arrayOf("menu.custom_options", "menu.custom_screen_info")

    fun ResourceLocation.rawKey() = if (namespace == Namespaces.MINECRAFT) path else toString()

    fun String.normalizeFormat() = FORMAT.replace(this) { "%${it.groupValues[1]}s" }

    /** Languages of all packs by code; a pack can not replace a language a lower one defines */
    fun AssetsManager.languages(): Map<String, LanguageInfo> {
        val languages: MutableMap<String, LanguageInfo> = TreeMap()
        val stack = (this as? SessionAssetsManager)?.packs
        if (stack != null) {
            for ((code, info) in stack.languages) languages[code] = LanguageInfo(info.name, info.region, info.bidirectional)
        } else for (pack in packs().asReversed()) {
            val parsed = try {
                parseLanguages(pack.properties?.language ?: pack.getOrNull(PACK_META)?.readJsonObject()?.get("language") ?: continue)
            } catch (error: Exception) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Invalid language metadata in $pack: ${error.message}" }
                continue
            }
            for ((code, info) in parsed) languages.putIfAbsent(code, info)
        }
        if (stack == null && languages.isEmpty()) languages[FALLBACK_LANGUAGE] = ENGLISH
        return languages
    }

    fun parseLanguages(section: Any): Map<String, LanguageInfo> {
        require(section is Map<*, *>) { "Not a map: $section" }
        val languages: MutableMap<String, LanguageInfo> = LinkedHashMap()
        for ((code, data) in section) {
            require(code is String && code.length in 1..16) { "Invalid language code: $code" }
            require(data is Map<*, *>) { "Invalid language $code" }
            val name = data["name"]
            val region = data["region"]
            val bidirectional = data["bidirectional"] ?: false
            require(name is String && name.isNotEmpty() && region is String && region.isNotEmpty() && bidirectional is Boolean) { "Invalid language $code" }
            languages[code] = LanguageInfo(name, region, bidirectional)
        }
        return languages
    }

    fun readTranslations(json: ByteArray, output: MutableMap<String, String>, builtin: Boolean = true) {
        Jackson.STRICT.factory.createParser(json).use { parser ->
            require(parser.nextToken() == JsonToken.START_OBJECT) { "Translations are not an object" }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                val key = parser.currentName()
                val value = when (parser.nextToken()) {
                    JsonToken.VALUE_STRING, JsonToken.VALUE_NUMBER_INT, JsonToken.VALUE_NUMBER_FLOAT -> parser.text
                    JsonToken.VALUE_TRUE -> "true"
                    JsonToken.VALUE_FALSE -> "false"
                    else -> throw IllegalArgumentException("Translation $key is not a primitive")
                }
                if (!builtin && NON_REPLACEABLE.any { key.startsWith(it) }) {
                    Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Ignoring translation $key from a resource pack" }
                    continue
                }
                output[key] = value.normalizeFormat()
            }
            require(parser.currentToken() == JsonToken.END_OBJECT && parser.nextToken() == null) { "Invalid translations" }
        }
    }

    fun MutableMap<String, String>.applyDeprecations(json: ByteArray?) {
        val rules = try {
            json?.let { Jackson.STRICT.readValue(it, Map::class.java) }
        } catch (_: IOException) {
            null
        } ?: return
        val removed = rules["removed"] as? List<*> ?: return
        val renamed = rules["renamed"] as? Map<*, *> ?: return
        if (removed.any { it !is String } || renamed.any { (old, new) -> old !is String || new !is String }) return

        for (key in removed) remove(key)
        for ((old, new) in renamed) {
            val value = remove(old)
            if (value == null) remove(new) else this[new as String] = value
        }
    }

    /** Our own texts cover the keys of all versions, older servers still send those the newest game dropped; [english] are the keys of ours if they were read already */
    private fun MutableMap<String, String>.restoreOwn(all: Map<String, String>, assets: AssetsManager, english: Set<String>?) {
        val dropped = all.keys - keys
        if (dropped.isEmpty() || IntegratedAssets.DEFAULTS !in assets.layers()) return
        val own = english ?: HashMap<String, String>().also { readTranslations(IntegratedAssets.DEFAULTS.read(ENGLISH_FILE) ?: return, it) }.keys
        for (key in dropped) if (key in own) this[key] = all.getValue(key)
    }

    private fun AssetsManager.read(path: ResourceLocation): ByteArray? = getOrNull(path)?.use { it.readAllBytes() }

    /** The content of a file; [bundled] if it is LibreBlock's own and not from the game or a pack. */
    private class Copy(val json: ByteArray, val bundled: Boolean)

    /** Visits every copy of [path], the lowest pack first, reading each only when asked; a session reads its pack stack */
    private fun AssetsManager.forEachCopy(path: ResourceLocation, action: (source: Any, builtin: Boolean, read: () -> List<Copy>) -> Unit) {
        val manager = (this as? SessionAssetsManager)?.packs ?: return packs().asReversed().forEach { pack ->
            action(pack, pack.builtin) { listOfNotNull(pack.read(path)?.let { Copy(it, pack === IntegratedAssets.DEFAULTS) }) }
        }
        manager.useStack { stack ->
            for (pack in stack.stackedPacks(path)) action(pack.resources.name, pack.knownNamespace == Namespaces.MINECRAFT) { pack.resources.copies(path) }
        }
    }

    private fun PackResources.copies(path: ResourceLocation) = when (this) {
        is AssetsManagerPackResources -> readSources(path.namespace, path.path).map { (source, json) -> Copy(json, source === IntegratedAssets.DEFAULTS) }
        else -> readAll(path.namespace, path.path).map { Copy(it, false) }
    }

    /** The packs of the game itself and of LibreBlock */
    private fun AssetsManager.layers() = ((this as? SessionAssetsManager)?.packs?.vanilla ?: this).packs()

    private fun AssetsManager.jar(): AssetsManager? = layers().firstOrNull { it is JarAssetsManager } ?: IntegratedAssets.DEFAULTS

    /** The translations of [code] on top of en_us, from every namespace and pack (lowest priority first) */
    fun stack(code: String, languages: Map<String, LanguageInfo>): List<String> {
        if (code == FALLBACK_LANGUAGE || code !in languages) return listOf(FALLBACK_LANGUAGE)
        return listOf(FALLBACK_LANGUAGE, code)
    }

    /** Codes no pack has, logged once until one has them: every reload loads the language again, also for the menus. */
    private val absent: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun warnAbsent(code: String, languages: Map<String, LanguageInfo>) {
        if (code in languages) {
            absent -= code
        } else if (code.isNotEmpty() && code != FALLBACK_LANGUAGE && absent.add(code)) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "The selected language $code does not exist, using $FALLBACK_LANGUAGE" }
        }
    }

    fun loadGame(code: String, assets: AssetsManager, jar: AssetsManager? = assets.jar()): GameLanguage {
        val preReload = assets is SessionAssetsManager && assets.preReload
        val languages = if (preReload) mapOf(FALLBACK_LANGUAGE to ENGLISH) else assets.languages()
        if (!preReload) warnAbsent(code, languages)
        val stack = stack(code, languages)
        val data: MutableMap<String, String> = HashMap()
        val bundled: MutableSet<String> = HashSet() // the keys whose text is from our own files
        var english: Set<String>? = null

        for (language in stack) {
            require(language.all { it in 'a'..'z' || it in '0'..'9' || it in "/._-" }) { "Invalid language code: $language" }
            var found = false
            for (namespace in assets.namespaces) {
                val path = ResourceLocation(namespace, "lang/$language.json")
                assets.forEachCopy(path) { source, builtin, read ->
                    val copies = try {
                        read()
                    } catch (error: IOException) {
                        found = true
                        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $path from $source: $error" }
                        emptyList()
                    }
                    for (copy in copies) {
                        found = true
                        val texts = HashMap<String, String>()
                        readTranslations(copy.json, texts, builtin)
                        if (copy.bundled) {
                            if (path == ENGLISH_FILE) english = texts.keys.toSet()
                            GameRuleNames.add(texts)
                            bundled += texts.keys
                        } else {
                            bundled -= texts.keys
                        }
                        data += texts
                    }
                }
            }
            if (!found) throw MissingTranslationsException(language)
        }
        val all = HashMap(data)
        data.applyDeprecations(jar?.let { try { it.read(DEPRECATED) } catch (_: IOException) { null } })
        data.restoreOwn(all, assets, english)
        GameRuleNames.restore(data, all, bundled)

        return GameLanguage(data, stack.size > 1 && languages[code]!!.bidirectional, preReload)
    }

    /** en_us from the client jar only, active before the first language load */
    fun builtin(jar: AssetsManager?): GameLanguage {
        val data: MutableMap<String, String> = HashMap()
        try {
            jar?.read(ENGLISH_FILE)?.let { readTranslations(it, data) }
            if (jar === IntegratedAssets.DEFAULTS) GameRuleNames.add(data)
            data.applyDeprecations(jar?.read(DEPRECATED))
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not load built-in translations: $error" }
        }
        return GameLanguage(data, preReload = true)
    }

    fun loadSession(code: String, assets: AssetsManager): Translator = Language(arrayOf(loadGame(code, assets), IntegratedLanguage.OWN))

    /** Loads [code] as a resource reload does; null keeps the previous language, [missing] gets the code without any translation file */
    fun reload(code: String, assets: AssetsManager, missing: (String) -> Unit = {}): Translator? {
        return try {
            loadSession(code, assets)
        } catch (error: MissingTranslationsException) {
            if (!assets.loaded) return null // the session ended during the reload
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { error.message }
            missing(error.code)
            null
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not load language $code: $error" }
            null
        }
    }

    fun loadBuiltin(assets: AssetsManager): Translator = Language(arrayOf(builtin(assets.jar()), IntegratedLanguage.OWN))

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
        return this.replace("\\n", "\n").normalizeFormat()
    }

    fun getFallbackTranslation(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean = false, vararg data: Any?): ChatComponent {
        if (key == null) return ChatComponent.of(key.toString(), null, parent, restricted)
        return PlaceholderUtil.format(key.rawKey(), parent, restricted, *data)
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


    fun load(language: String, version: Version?, assets: AssetsManager, path: ResourceLocation = ResourceLocation.of("lang/"), integrated: Boolean = true): Translator {
        val name = language.lowercase()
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
