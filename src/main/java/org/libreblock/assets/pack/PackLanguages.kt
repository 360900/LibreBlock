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

package org.libreblock.assets.pack

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException

class TranslationsMissingException(val code: String) : Exception("No translations for $code")

class PackTranslations(val codes: List<String>, val data: Map<String, Map<String, String>>, val bidirectional: Boolean)

object PackLanguages {
    const val DEFAULT_CODE = "en_us"
    val DEFAULT = mapOf(DEFAULT_CODE to LanguageInfo("US", "English"))
    val VANILLA_NAMESPACES = setOf("minecraft", "realms")
    private val FORMAT = Regex("%(\\d+\\$)?[\\d.]*[df]")
    private val RESTRICTED = listOf("menu.custom_options", "menu.custom_screen_info")

    /** Languages declared by the packs (bottom to top); the lowest declaration of a code wins */
    fun collect(packs: List<PackResources>): Map<String, LanguageInfo> {
        val result = LinkedHashMap<String, LanguageInfo>()
        for (pack in packs) {
            val section = try {
                pack.root("pack.mcmeta")?.let { PackMetadata.parseRoot(it)["language"] } ?: continue
            } catch (error: Exception) {
                continue
            }
            val languages = try {
                PackMetadata.readLanguages(section)
            } catch (error: Exception) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Invalid languages in ${pack.name}: $error" }
                continue
            }
            for ((code, info) in languages) result.putIfAbsent(code, info)
        }
        return result
    }

    fun convert(value: String) = FORMAT.replace(value) { "%" + (it.groups[1]?.value ?: "") + "s" }

    private fun namespaces(stack: PackStack) = stack.packs.flatMapTo(LinkedHashSet()) { it.resources.namespaces ?: VANILLA_NAMESPACES }

    /** Loads en_us and the [selected] code (when listed); throws when a code has no file or a file is invalid */
    fun load(stack: PackStack, selected: String, languages: Map<String, LanguageInfo>): PackTranslations {
        val codes = listOf(DEFAULT_CODE) + listOfNotNull(selected.takeIf { it != DEFAULT_CODE && it in languages })
        val data = HashMap<String, MutableMap<String, String>>()
        val namespaces = namespaces(stack)
        for (code in codes) {
            var found = false
            for (namespace in namespaces) {
                for (resource in stack.stack(ResourceLocation(namespace, "lang/$code.json"))) {
                    found = true
                    val bytes = try {
                        resource.read()
                    } catch (error: IOException) {
                        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read ${resource.location} of ${resource.pack.resources.name}: $error" }
                        continue
                    }
                    val root = PackMetadata.parseRoot(bytes)
                    val target = data.getOrPut(namespace) { HashMap() }
                    val trusted = resource.pack.knownNamespace == "minecraft"
                    for ((key, value) in root) {
                        if (value == null || value is Map<*, *> || value is List<*>) throw PackMetadataException("Invalid translation $key in ${resource.location}")
                        if (!trusted && RESTRICTED.any { key.toString().startsWith(it) }) continue
                        target[key.toString()] = convert(value.toString())
                    }
                }
            }
            if (!found) throw TranslationsMissingException(code)
        }
        return PackTranslations(codes, data, codes.size > 1 && languages[codes.last()]?.bidirectional == true)
    }
}
