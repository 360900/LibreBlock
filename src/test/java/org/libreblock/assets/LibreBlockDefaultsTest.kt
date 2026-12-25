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

package org.libreblock.assets

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.lang.LanguageData
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.effects.potion.Potions
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.singleplayer.creation.WorldFolder
import org.libreblock.util.KUtil.toResourceLocation
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile

class LibreBlockDefaultsTest {
    private val languagePath = ResourceLocation.of("lang/")
    private val enUsPath = ResourceLocation(Namespaces.MINECRAFT, "lang/en_us.json")
    private val fontPath = ResourceLocation(Namespaces.MINECRAFT, "font/default.json")

    private class MemoryAssetsManager(private val files: Map<ResourceLocation, String>) : AssetsManager {
        override val loaded = true

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())

        override fun getOrNull(path: ResourceLocation): InputStream? {
            return files[path]?.toByteArray()?.let { ByteArrayInputStream(it) }
        }

        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in files) this else null
    }

    private fun pack(language: Map<String, String> = emptyMap(), font: String? = null): MemoryAssetsManager {
        val files = mutableMapOf<ResourceLocation, String>()
        if (language.isNotEmpty()) {
            files[enUsPath] = language.entries.joinToString(",", "{", "}") { (key, value) -> "\"$key\":\"$value\"" }
        }
        if (font != null) files[fontPath] = font
        return MemoryAssetsManager(files)
    }

    private fun load(user: MemoryAssetsManager? = null, default: MemoryAssetsManager? = null, vanilla: MemoryAssetsManager? = null): PriorityAssetsManager {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val assets = PriorityAssetsManager()
        user?.let { assets += it }
        assets += IntegratedAssets.DEFAULTS
        default?.let { assets += it }
        vanilla?.let { assets += it }
        assets += IntegratedAssets.DEFAULT
        assets.load()
        return assets
    }

    private fun font(assets: AssetsManager) = assets[fontPath].readBytes().decodeToString()

    private fun Translator.text(key: String) = forceTranslate(key.toResourceLocation()).message

    private fun ours(): LanguageData {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        return LanguageUtil.loadJsonLanguage(IntegratedAssets.DEFAULTS[enUsPath].readJsonObject())
    }

    private fun translate(assets: PriorityAssetsManager): Translator = LanguageUtil.loadLanguage("en_us", assets, json = true, languagePath)!!

    @Test
    fun `user pack overrides our font and language`() {
        val assets = load(user = pack(mapOf("addServer.add" to "User text"), "User font"))
        assertEquals("User font", font(assets))
        assertEquals("User text", translate(assets).text("addServer.add"))
    }

    @Test
    fun `our defaults override the default pack`() {
        val assets = load(default = pack(mapOf("addServer.add" to "Default text"), "Default font"))
        assertEquals(font(IntegratedAssets.DEFAULTS), font(assets))
        assertEquals(ours()["addServer.add"], translate(assets).text("addServer.add"))
    }

    /** data/resource-packs rule 51: declining a required pack closes the connection with this text as the reason, so it reads as one and not as the Disconnect button. */
    @Test
    fun `required pack decline reason is a reason`() {
        val language = translate(load())
        assertEquals("This server requires its resource pack", language.text("multiplayer.requiredTexturePrompt.disconnect"))
        assertNotEquals(language.text("menu.disconnect"), language.text("multiplayer.requiredTexturePrompt.disconnect"))
    }

    /** The hint of a cushion shows once the player sits: it names the key to get off, like the hint of every other vehicle. */
    @Test
    fun `the hint on a cushion tells how to get off`() {
        val languages = IntegratedAssets.DEFAULTS[ResourceLocation(Namespaces.MINECRAFT, "pack.mcmeta")].readJsonObject()["language"] as Map<*, *>
        val wrong = languages.keys.filter { language ->
            val texts = LanguageUtil.loadJsonLanguage(IntegratedAssets.DEFAULTS[ResourceLocation(Namespaces.MINECRAFT, "lang/$language.json")].readJsonObject())
            texts["mount.sit"].isNullOrBlank() || texts["mount.sit"] != texts["mount.onboard"]
        }
        assertEquals(emptyList<Any?>(), wrong)
    }

    /** A layer line of a tooltip and a pattern button of the loom show nothing else that names the colour. */
    @Test
    fun `every language tells the colours of a banner pattern apart`() {
        val colours = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
        val prefix = "block.minecraft.banner."
        val patterns = ours().keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix).substringBefore('.') }.toSet()
        assertEquals(43, patterns.size)
        val same = mutableListOf<String>()
        val languages = IntegratedAssets.DEFAULTS[ResourceLocation(Namespaces.MINECRAFT, "pack.mcmeta")].readJsonObject()["language"] as Map<*, *>
        for (language in languages.keys) {
            val texts = LanguageUtil.loadJsonLanguage(IntegratedAssets.DEFAULTS[ResourceLocation(Namespaces.MINECRAFT, "lang/$language.json")].readJsonObject())
            for (pattern in patterns) {
                val names = colours.map { texts["$prefix$pattern.$it"] }
                if (names.any { it.isNullOrBlank() } || names.toSet().size != colours.size) same += "$language $pattern"
            }
        }
        assertEquals(emptyList<String>(), same)
    }

    @Test
    fun `fullscreen resolution row reads as ui screens 40 names it`() {
        val language = translate(load())
        assertEquals("Fullscreen Resolution", language.text("options.fullscreen.resolution"))
        assertEquals("Current", language.text("options.fullscreen.current"))
        assertEquals("1920x1080 @ 60 Hz, 24-bit", language.forceTranslate("options.fullscreen.entry".toResourceLocation(), 1920, 1080, 60, 24).message)
    }

    /** The translation keys of spec `data/potion-effects`; a potency names the level, which is the amplifier plus 1. */
    @Test
    fun `potion names and tooltip texts`() {
        val language = translate(load())
        val ours = ours()
        val items = listOf("potion", "splash_potion", "lingering_potion", "tipped_arrow")
        val keys = items.flatMap { item -> (Potions.ENTRIES.map { it.baseName } + "empty").map { "item.minecraft.$item.effect.$it" } } +
            Potions.ENTRIES.flatMap { it.effects }.map { "effect.minecraft.${it.effect.path}" } +
            listOf("movement_speed", "attack_damage", "safe_fall_distance", "luck", "waypoint_transmit_range").map { "attribute.name.$it" } +
            (0..2).flatMap { listOf("attribute.modifier.plus.$it", "attribute.modifier.take.$it") } +
            listOf("potion.withAmplifier", "potion.withDuration", "effect.duration.infinite", "effect.none", "potion.whenDrank")
        for (key in keys) assertNotNull(ours[key], key)
        assertEquals(listOf("II", "III", "IV", "V", "VI"), (1..5).map { language.text("potion.potency.$it") })
        val strength = language.forceTranslate("potion.withAmplifier".toResourceLocation(), language.text("effect.minecraft.strength"), language.text("potion.potency.1"))
        assertEquals(language.text("effect.minecraft.strength") + " II", strength.message)
    }

    /** Contained stacks, loaded projectiles and grouped stars pass the count first; upside-down English reads backwards */
    @Test
    fun `count lines name the count before the item`() {
        val lang = Path.of("src/main/resources/assets_defaults/minecraft/lang")
        val files = Files.list(lang).use { stream -> stream.filter { it.toString().endsWith(".json") && it.fileName.toString() != "en_ud.json" }.toList() }
        assertEquals("64x Stone", String.format(ours()["container.shulkerBox.itemCount"]!!, "64", "Stone"))
        for (file in files) {
            val language = LanguageUtil.loadJsonLanguage(Files.newInputStream(file).readJsonObject())
            for (key in listOf("container.shulkerBox.itemCount", "item.minecraft.crossbow.projectile.multiple", "item.minecraft.firework_rocket.multiple_stars")) {
                assertEquals("64x Stone", String.format(language[key]!!, "64", "Stone").replace('×', 'x'), "$file $key")
            }
        }
    }

    /** ui/screens statement 24: a hardcore death shows its own title, not the ordinary one. */
    @Test
    fun `hardcore death screen title differs from the ordinary one`() {
        val language = translate(load())
        assertEquals("You Died!", language.text("deathScreen.title"))
        assertEquals("Game Over!", language.text("deathScreen.title.hardcore"))
        assertEquals("Spectate World", language.text("deathScreen.spectate"))
    }

    @Test
    fun `book editor buttons read as ui screens 63 names them`() {
        val language = translate(load())
        assertEquals("Sign", language.text("book.signButton"))
        assertEquals("Done", language.text("gui.done"))
    }

    /** The Sign button uses the verb of the signing screen's title, not the word for a sign board. */
    @Test
    fun `the sign button of a book signs in every language`() {
        val other = setOf("az_az", "ba_ru", "ca_es", "cv_cu", "et_ee", "fo_fo", "gl_es", "id_id", "jbo_en", "jv_id", "kw_gb", "nah", "qcb_es", "qid", "qya_aa", "sah_sah", "sq_al", "szl", "th_th", "tt_ru", "zh_cn", "zlm_arab")
        val folder = java.io.File("src/main/resources/assets_defaults/minecraft/lang")
        for (file in folder.listFiles()!!.filter { it.extension == "json" && it.nameWithoutExtension !in other }) {
            val texts = org.libreblock.util.json.Jackson.MAPPER.readValue(file, Map::class.java)
            val button = texts["book.signButton"] as String? ?: continue
            val title = texts["book.sign.title"] as String? ?: continue
            assertTrue(button.lowercase() in title.lowercase(), "${file.name}: $button, but $title")
        }
    }

    /** ui/world-create statements 3 and 26: a new world is named `selectWorld.newWorld`, "New World" in English, not the Create button's text. */
    @Test
    fun `default world name is New World`() {
        val language = translate(load())
        assertEquals("New World", language.text("selectWorld.newWorld"))
        assertEquals("New World", WorldFolder.base("   ", language.text("selectWorld.newWorld")))
        assertNotEquals(language.text("selectWorld.create"), language.text("selectWorld.newWorld"))
    }

    /** A villager is named `entity.minecraft.villager.<profession>` (profession ids of data/builtin-registries 4), as in the summon message (entity/types, Summoning 8); an unemployed one reads as a villager. */
    @Test
    fun `villager names for every profession and the wandering trader`() {
        val language = translate(load())
        val professions = listOf("none", "armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman", "fletcher", "leatherworker", "librarian", "mason", "nitwit", "shepherd", "toolsmith", "weaponsmith")
        val names = professions.associateWith { language.text("entity.minecraft.villager.$it") }
        for ((profession, name) in names) assertNotNull(ours()["entity.minecraft.villager.$profession"], profession)
        assertEquals("Villager", names["none"])
        assertEquals(language.text("entity.minecraft.villager"), names["none"])
        assertEquals("Farmer", names["farmer"])
        assertEquals(professions.size, names.values.toSet().size)
        val summoned = { name: String? -> language.forceTranslate("commands.summon.success".toResourceLocation(), name).message }
        assertEquals("Summoned Villager", summoned(names["none"]))
        assertEquals("Summoned Armorer", summoned(names["armorer"]))
        assertEquals("Summoned Wandering Trader", summoned(language.text("entity.minecraft.wandering_trader")))
    }

    @Test
    fun `vanilla fills keys our defaults lack`() {
        val assets = load(vanilla = pack(mapOf("vanilla.only.key" to "Vanilla only")))
        assertEquals("Vanilla only", translate(assets).text("vanilla.only.key"))
    }

    @Test
    fun `every bundled asset has a valid identifier path`() {
        for (prefix in listOf("assets", "assets_defaults", "assets_override")) {
            val root = Path.of(javaClass.classLoader.getResource("$prefix/.assets")!!.toURI()).parent
            val invalid = Files.walk(root).use { files ->
                files.filter { it.isRegularFile() && it.parent != root }.map { root.relativize(it).invariantSeparatorsPathString.substringAfter('/') }.filter { !PackResources.validPath(it) }.toList()
            }
            assertEquals(emptyList<String>(), invalid, prefix)
        }
    }

    /** Font definitions of all packs are joined, so a sheet named like one of the game's would be cut by its grid too. */
    @Test
    fun `our font sheets have names of their own`() {
        load()
        val game = setOf("ascii", "accented", "nonlatin_european", "ascii_sga", "asciillager").map { "minecraft:font/$it.png" }
        val fonts = listOf("include/default", "alt", "illageralt")
        val sheets = fonts.flatMap { font ->
            val providers = IntegratedAssets.DEFAULTS[ResourceLocation(Namespaces.MINECRAFT, "font/$font.json")].readJsonObject()["providers"] as List<*>
            providers.mapNotNull { (it as Map<*, *>)["file"] as String? }
        }
        assertEquals(emptyList<String>(), sheets.filter { it in game })
        for (sheet in sheets) assertNotNull(IntegratedAssets.DEFAULTS.getOrNull(ResourceLocation(Namespaces.MINECRAFT, "textures/${sheet.substringAfter(':')}")), sheet)
    }

    /** An inactive slider takes Enter, so its hint names the key instead of refusing the keyboard. */
    @Test
    fun `the slider hint names the key that starts a change`() {
        val english = IntegratedAssets.DEFAULTS.also { load() }[enUsPath].readJsonObject()["narration.slider.usage.focused.keyboard_cannot_change_value"].toString()
        assertEquals(true, "Enter" in english, english)
    }

    /** The dialog before a world is optimized has the same second button as the one before it is played. */
    @Test
    fun `the button that skips the backup promises no playing`() {
        load()
        for ((language, play) in listOf("en_us" to "Play", "en_gb" to "Play", "de_de" to "spielen", "de_at" to "spielen", "de_ch" to "spielen")) {
            val text = IntegratedAssets.DEFAULTS[ResourceLocation(Namespaces.MINECRAFT, "lang/$language.json")].readJsonObject()["selectWorld.backupJoinSkipButton"].toString()
            assertEquals(false, text.contains(play, ignoreCase = true), text)
        }
    }
}
