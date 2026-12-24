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

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.language.LanguageUtil.applyDeprecations
import org.libreblock.data.language.lang.LanguageData
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.KUtil.toResourceLocation
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

class LanguageLayersTest {
    private val languagePath = ResourceLocation.of("lang/")
    private val enUsPath = ResourceLocation(Namespaces.MINECRAFT, "lang/en_us.json")

    private class MemoryAssetsManager(private val files: Map<String, String>) : AssetsManager {
        override val loaded = true

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())

        override fun getOrNull(path: ResourceLocation): InputStream? {
            return files["${path.namespace}/${path.path}"]?.toByteArray()?.let { ByteArrayInputStream(it) }
        }

        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if ("${path.namespace}/${path.path}" in files) this else null
    }

    private fun languageFile(values: Map<String, String>): MemoryAssetsManager {
        val json = values.entries.joinToString(",", "{", "}") { (key, value) -> "\"$key\":\"$value\"" }
        return MemoryAssetsManager(mapOf("${enUsPath.namespace}/${enUsPath.path}" to json))
    }

    private fun ours(language: String = "en_us"): LanguageData {
        return LanguageUtil.loadJsonLanguage(IntegratedAssets.DEFAULTS[ResourceLocation(enUsPath.namespace, "lang/$language.json")].readJsonObject())
    }

    private fun load(vanilla: Map<String, String>, pack: Map<String, String> = emptyMap()): Translator {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val assets = PriorityAssetsManager()
        if (pack.isNotEmpty()) assets += languageFile(pack)
        assets += IntegratedAssets.DEFAULTS
        assets += languageFile(vanilla)
        assets.load()
        return LanguageUtil.loadLanguage("en_us", assets, json = true, languagePath)!!
    }

    @Test
    fun `our text overrides vanilla`() {
        val translator = load(mapOf("addServer.add" to "Vanilla text"))
        assertEquals(ours()["addServer.add"], translator.forceTranslate("addServer.add".toResourceLocation()).message)
    }

    @Test
    fun `vanilla only key resolves`() {
        val translator = load(mapOf("vanilla.only.key" to "Vanilla only"))
        assertEquals("Vanilla only", translator.forceTranslate("vanilla.only.key".toResourceLocation()).message)
    }

    @Test
    fun `user pack overrides ours`() {
        val translator = load(mapOf("addServer.add" to "Vanilla text"), mapOf("addServer.add" to "Pack text"))
        assertEquals("Pack text", translator.forceTranslate("addServer.add".toResourceLocation()).message)
    }

    @Test
    fun `a mannequin's default description does not repeat its name`() {
        assertEquals("Mannequin", ours()["entity.minecraft.mannequin"])
        assertEquals("NPC", ours()["entity.minecraft.mannequin.label"])
        for (language in listOf("en_au", "en_ca", "en_gb", "en_nz", "en_pt", "enp", "enws")) assertEquals("NPC", ours(language)["entity.minecraft.mannequin.label"], language)
        for ((language, label) in mapOf("de_de" to "NPC", "ja_jp" to "NPC", "pt_br" to "NPC", "fr_fr" to "PNJ", "es_es" to "PNJ", "it_it" to "PNG")) assertEquals(label, ours(language)["entity.minecraft.mannequin.label"], language)
    }

    /** rendering/text rule 56: a renamed `.new` item key replaces the item's name. */
    @Test
    fun `renamed item names are not placeholders`() {
        val data = ours()
        val renamed = data.keys.filter { it.startsWith("item.minecraft.") && it.endsWith(".new") }
        data.applyDeprecations(renamed.joinToString(",", "{\"removed\":[],\"renamed\":{", "}}") { "\"$it\":\"${it.removeSuffix(".new")}\"" }.toByteArray())
        assertEquals("Netherite Upgrade", data["item.minecraft.netherite_upgrade_smithing_template"])
        assertEquals("Snout", data["item.minecraft.piglin_banner_pattern"])
        for (key in renamed) assertNotEquals("New", data[key.removeSuffix(".new")], key)
    }

    @Test
    fun `placeholders are valid`() {
        val pattern = Regex("%(\\d+)\\$[sd]")
        for ((key, text) in ours()) {
            val indices = pattern.findAll(text).map { it.groupValues[1].toInt() }.toList()
            assertEquals(indices.size, indices.toSet().size, "duplicate placeholder index in $key")
            assertEquals((1..indices.size).toList(), indices.sorted(), "invalid placeholder index in $key")
        }
    }
}
