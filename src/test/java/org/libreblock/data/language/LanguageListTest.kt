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
import org.libreblock.test.BundledLanguages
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
        val texts = BundledLanguages.texts("selectWorld.edit.backupSize")
        for (language in IntegratedAssets.DEFAULTS.languages().keys) {
            val text = texts[language]?.get("selectWorld.edit.backupSize") ?: continue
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

    @Test
    fun `bundled languages have no texts of a friends list`() {
        // the social screen and the player options use these
        val used = setOf("gui.friends.my_profile_name.narration", "gui.friends.player_options", "gui.friends.presence.status.offline",
            "gui.friends.presence.status.online", "gui.friends.sort", "gui.friends.sort.alphabetical", "gui.friends.sort.presence")
        val prefixes = listOf("gui.friends.", "key.friends", "options.friendsList", "options.allowFriendRequests", "options.sharePresence",
            "options.inGameNotification", "gui.player_options.send_request", "gui.player_options.cancel_request", "gui.player_options.unfriend")
        val texts = BundledLanguages.texts { key -> prefixes.any { key.startsWith(it) } || "friends_only" in key }
        for ((code, language) in texts) assertEquals(used, language.keys, code)
    }

    @Test
    fun `the disk-full dialog has both sentences in every language`() {
        val key = "selectWorld.diskSpace.failure"
        val logKey = "selectWorld.crashLog"
        val languages = BundledLanguages.texts(key, logKey)
        val texts = languages.mapValues { it.value[key].orEmpty() }
        assertEquals("The world's server ran out of disk space.\nFree some space before retrying.", texts["en_us"])
        assertEquals(emptySet<String>(), texts.filterValues { text -> text.lines().let { it.size != 2 || it.any(String::isBlank) } }.keys)
        assertEquals("Crash log: %s", languages.getValue("en_us")[logKey])
        for ((code, entries) in languages) {
            val log = entries[logKey].orEmpty()
            assertEquals(2, log.split("%s").size, code)
            assertTrue(log.replace("%s", "").codePoints().anyMatch(Character::isLetter), code)
        }
    }

    @Test
    fun `terrain recovery tells command line players to use the world list in every language`() {
        val key = "selectWorld.openFromList"
        val texts = BundledLanguages.texts(key).mapValues { it.value[key].orEmpty() }
        assertEquals("Open the world from the world list.", texts.getValue("en_us"))
        assertEquals(emptySet<String>(), texts.filterValues(String::isBlank).keys)
    }

    /** The slider shows these at 70 and 110. */
    @Test
    fun `bundled field of view names are not another angle`() {
        val languages = BundledLanguages.texts("options.fov.min", "options.fov.max") - "en_ud"
        for ((key, angle) in listOf("options.fov.min" to 70, "options.fov.max" to 110)) {
            assertEquals(emptyMap<String, Int>(), languages.mapValues { (_, texts) -> texts[key]!!.toIntOrNull() ?: angle }.filterValues { it != angle }, key)
        }
    }

    @Test
    fun `forcing the guest game mode asks for guest commands to be off`() {
        val key = "options.worldOptions.guest.force_game_mode.off.commands.tooltip"
        val texts = BundledLanguages.texts(key).mapValues { it.value[key] }
        val english = "Turn off guest command access to force a game mode."
        assertEquals(emptySet<String>(), texts.filter { (code, text) -> code != "en_us" && code != "en_ud" && text == "Commands must be on to force a game mode." }.keys)
        assertEquals(english, texts["en_us"])
        assertEquals(english, texts["en_gb"])
        assertEquals("Der Befehlszugriff für Gäste muss ausgeschaltet sein, um einen Spielmodus zu erzwingen.", texts["de_de"])
        assertEquals("L'accès aux commandes des invités doit être désactivé pour imposer un mode de jeu.", texts["fr_fr"])
    }

    /** The slider shows these alone, without adding its caption. */
    @Test
    fun `bundled chunk fade values hold their caption`() {
        val languages = BundledLanguages.texts("options.chunkFade", "options.chunkFade.none", "options.chunkFade.seconds")
        for (key in listOf("options.chunkFade.none", "options.chunkFade.seconds")) {
            assertEquals(emptySet<String>(), languages.filterValues { it["options.chunkFade"]!! !in it[key]!! }.keys, key)
        }
    }

    /** The team name already has brackets. */
    @Test
    fun `bundled team messages add no brackets or colon`() {
        val wrong = BundledLanguages.texts("chat.type.team.text").filter { (code, texts) -> texts["chat.type.team.text"] != if (code == "en_ud") "%3\$s <%2\$s> %1\$s" else "%1\$s <%2\$s> %3\$s" }.keys
        assertEquals(emptySet<String>(), wrong)
    }

    /** The argument is whether the player is online, not why they are muted. */
    @Test
    fun `bundled muted and blocked status wrap the presence`() {
        for ((status, word) in listOf("gui.player_options.status.muted" to "gui.player_interactions.tab_muted", "gui.player_options.status.blocked" to "gui.socialInteractions.status_blocked")) {
            val wrong = BundledLanguages.texts(word, status).filter { (_, texts) -> texts[word]!! !in texts[status]!! || "(%1\$s)" !in texts[status]!! }.keys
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
        val same = BundledLanguages.texts("book.signButton", "gui.done").filter { (_, texts) -> texts["book.signButton"] == texts["gui.done"]!! }.keys
        assertEquals(emptySet<String>(), same)
    }
}
