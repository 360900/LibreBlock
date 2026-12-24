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
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.data.language.lang.LanguageInfo
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.json.Jackson
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

class LanguageListTest {

    private class Meta(private val json: String?) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation) = json?.takeIf { path == LanguageUtil.PACK_META }?.let { ByteArrayInputStream(it.toByteArray()) }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation) = if (getOrNull(path) != null) this else null
    }

    private fun meta(vararg languages: Pair<String, String>) = Meta(languages.joinToString(",", """{"language":{""", "}}") { (code, name) -> """"$code":{"name":"$name","region":"R"}""" })

    private fun info(name: String) = LanguageInfo(name, "R")

    private fun list(vararg packs: Meta) = PriorityAssetsManager().apply { packs.forEach { this += it } }.languages()

    @Test
    fun `merges every pack and the lower one keeps a language`() {
        assertEquals(mapOf("de_de" to info("Deutsch"), "en_us" to info("English"), "fr_fr" to info("Francais")), list(meta("de_de" to "Pack"), meta("de_de" to "Deutsch", "en_us" to "English"), meta("fr_fr" to "Francais")))
    }

    @Test
    fun `skips packs without a valid list`() {
        assertEquals(mapOf("en_us" to info("English")), list(Meta("""{"pack":{}}"""), Meta("{"), meta("en_us" to "English")))
    }

    @Test
    fun `falls back without any list`() {
        assertEquals(mapOf(LanguageUtil.FALLBACK_LANGUAGE to LanguageUtil.ENGLISH), list(Meta(null)))
    }

    @Test
    fun `a reloaded pack stack lists exactly the collected languages`() {
        val base = Meta(null)
        val vanilla = listOf(PackSources.vanilla { AssetsManagerPackResources(base) })
        val packs = PackStackAssetsManager(base, vanilla)
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply { this.packs = packs; this += packs }
        assertEquals(setOf(LanguageUtil.FALLBACK_LANGUAGE), assets.languages().keys)
        packs.load()
        assertEquals(emptyMap<String, LanguageInfo>(), assets.languages())
    }

    @Test
    fun `the backup size has a unit in every language`() {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        for (language in IntegratedAssets.DEFAULTS.languages().keys) {
            val text = IntegratedAssets.DEFAULTS.getOrNull(ResourceLocation.of("minecraft:lang/$language.json"))?.use { Jackson.MAPPER.readTree(it) }?.get("selectWorld.edit.backupSize")?.asText() ?: continue
            assertTrue((if (language == "en_ud") "ᗺᴉW" else "MiB") in text, "$language: $text")
        }
    }

    @Test
    fun `bundled pack meta matches bundled language files`() {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        val listed = IntegratedAssets.DEFAULTS.languages()
        assertTrue(LanguageUtil.FALLBACK_LANGUAGE in listed)
        assertTrue(listed.size > 1, "expected bundled translations beyond en_us")

        val dir = IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")
        assertNotNull(dir)
        val files = Files.list(Path.of(dir!!.toURI())).use { stream ->
            stream.filter { Files.isRegularFile(it) && it.extension == "json" }
                .map { it.nameWithoutExtension }
                .toList()
                .toSet()
        }
        assertEquals(files, listed.keys)
        for ((code, info) in listed) {
            assertFalse(info.name.isBlank() || info.region.isBlank(), "invalid display name for $code: $info")
            val stream = IntegratedAssets.DEFAULTS.getOrNull(ResourceLocation(Namespaces.MINECRAFT, "lang/$code.json"))
            assertNotNull(stream, "missing bundled language file for $code")
            stream!!.close()
        }
    }

    @Test
    fun `bundled upside-down English is generated from the current English`() {
        val dir = Path.of(IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")!!.toURI())
        val english = Jackson.MAPPER.readTree(dir.resolve("en_us.json").toFile())
        val flipped = Jackson.MAPPER.readTree(dir.resolve("en_ud.json").toFile())
        val stale = english.properties().filter { (key, value) -> !key.startsWith("language.") && flipped[key]?.asText() != upsideDown(value.asText()) }.map { it.key }
        assertEquals(emptyList<String>(), stale, "regenerate en_ud with util/lang/translate.py en_ud")
    }

    /** The slider shows these at 70 and 110. */
    @Test
    fun `bundled field of view names are not another angle`() {
        val dir = Path.of(IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")!!.toURI())
        val languages = Files.list(dir).use { files -> files.filter { it.extension == "json" && it.nameWithoutExtension != "en_ud" }.toList() }.associate { it.nameWithoutExtension to Jackson.MAPPER.readTree(it.toFile()) }
        for ((key, angle) in listOf("options.fov.min" to 70, "options.fov.max" to 110)) {
            assertEquals(emptyMap<String, Int>(), languages.mapValues { (_, texts) -> texts[key].asText().toIntOrNull() ?: angle }.filterValues { it != angle }, key)
        }
    }

    /** The slider shows these alone, without adding its caption. */
    @Test
    fun `bundled chunk fade values hold their caption`() {
        val dir = Path.of(IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")!!.toURI())
        val languages = Files.list(dir).use { files -> files.filter { it.extension == "json" }.toList() }.associate { it.nameWithoutExtension to Jackson.MAPPER.readTree(it.toFile()) }
        for (key in listOf("options.chunkFade.none", "options.chunkFade.seconds")) {
            assertEquals(emptySet<String>(), languages.filterValues { it["options.chunkFade"].asText() !in it[key].asText() }.keys, key)
        }
    }

    private fun bundled(): Map<String, Map<String, String>> {
        val dir = Path.of(IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")!!.toURI())
        val files = Files.list(dir).use { files -> files.filter { it.extension == "json" }.toList() }
        return files.associate { file -> file.nameWithoutExtension to Jackson.MAPPER.readTree(file.toFile()).properties().associate { (key, value) -> key to value.asText() } }
    }

    /** The team name already has brackets. */
    @Test
    fun `bundled team messages add no brackets or colon`() {
        val wrong = bundled().filter { (code, texts) -> texts["chat.type.team.text"] != if (code == "en_ud") "%3\$s <%2\$s> %1\$s" else "%1\$s <%2\$s> %3\$s" }.keys
        assertEquals(emptySet<String>(), wrong)
    }

    /** The argument is whether the player is online, not why they are muted. */
    @Test
    fun `bundled muted and blocked status wrap the presence`() {
        for ((status, word) in listOf("gui.player_options.status.muted" to "gui.player_interactions.tab_muted", "gui.player_options.status.blocked" to "gui.socialInteractions.status_blocked")) {
            val wrong = bundled().filter { (_, texts) -> texts[word]!! !in texts[status]!! || "(%1\$s)" !in texts[status]!! }.keys
            assertEquals(emptySet<String>(), wrong, status)
        }
    }

    private companion object {
        val FLIP = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,!?'\"()[]{}<>&_;".zip("ɐqɔpǝɟᵷɥᴉɾʞꞁɯuodbɹsʇnʌʍxʎzⱯᗺƆᗡƎℲ⅁HIՐꞰꞀWNOԀῸᴚSⱵ∩ΛMX⅄Z0ƖᄅƐㄣϛ9ㄥ86˙'¡¿,„)(][}{><⅋‾;").associate { (from, to) -> from.code to to.toString() }
        val TOKEN = Regex("%(?:\\d+\\$)?[sd]|%%|\n")

        /** util/lang/translate.py's upside_down */
        fun upsideDown(text: String): String {
            val tokens = mutableListOf<String>()
            var last = 0
            for (match in TOKEN.findAll(text)) {
                tokens += text.substring(last, match.range.first)
                tokens += match.value
                last = match.range.last + 1
            }
            tokens += text.substring(last)
            return tokens.asReversed().joinToString("") { token -> if (TOKEN.matches(token)) token else token.codePoints().toArray().reversed().joinToString("") { FLIP[it] ?: Character.toString(it) } }
        }
    }

    /** Both buttons stand side by side in the book. */
    @Test
    fun `signing a book is not named like closing it`() {
        val dir = Path.of(IntegratedAssets::class.java.classLoader.getResource("assets_defaults/minecraft/lang")!!.toURI())
        val same = Files.list(dir).use { files -> files.filter { it.extension == "json" }.toList() }.filter { val texts = Jackson.MAPPER.readTree(it.toFile()); texts["book.signButton"]?.asText() == texts["gui.done"].asText() }.map { it.nameWithoutExtension }
        assertEquals(emptyList<String>(), same)
    }
}
