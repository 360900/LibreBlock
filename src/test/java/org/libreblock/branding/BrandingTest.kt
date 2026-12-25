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

package org.libreblock.branding

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.nodes.RootNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.CreditsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugFormat
import org.libreblock.terminal.commands.AccountManageCommand
import org.libreblock.terminal.commands.HelpCommand
import org.libreblock.terminal.commands.QuitCommand
import org.libreblock.test.BundledLanguages
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BrandingTest {

    @Test
    fun `libreblock cube icon is bundled as a 256x256 png`() {
        val stream = IntegratedAssets.DEFAULT.getOrNull(libreblock("textures/gui/title/icon.png"))
        assertNotNull(stream)
        val image = stream.use { ImageIO.read(it) }
        assertNotNull(image)
        assertEquals(256, image.width)
        assertEquals(256, image.height)
    }

    @Test
    fun `splashes load from libreblock assets with locale fallback and no vanilla references`() {
        val splashes = TitleScreen.loadSplashes(IntegratedAssets.DEFAULT, "en_us")
        assertTrue(splashes.size >= 15, "Expected around 20 starter splashes, got ${splashes.size}")
        assertEquals(splashes, TitleScreen.loadSplashes(IntegratedAssets.DEFAULT, "xx_unknown"))
        for (line in splashes) {
            assertFalse(line.contains("minecraft", ignoreCase = true), "Splash mentions Minecraft: $line")
            assertFalse(line.contains("mojang", ignoreCase = true), "Splash mentions Mojang: $line")
        }
    }

    @Test
    fun `end poem comes from libreblock assets and not vanilla text`() {
        val stream = IntegratedAssets.DEFAULT.getOrNull(libreblock("texts/end.txt"))
        assertNotNull(stream)
        val poem = stream.bufferedReader().use { it.readText() }
        assertTrue(poem.contains("PLAYERNAME"))
        assertFalse(BRANDS.containsMatchIn(poem))
    }

    @Test
    fun `credits screen uses libreblock header, bundled credits and gpl notice`() {
        assertEquals("LibreBlock", CreditsScreen.HEADER_TEXT)
        val entries = CreditsScreen.loadCredits(IntegratedAssets.DEFAULT)
        val text = entries.joinToString("\n") { it.text }
        assertTrue(text.contains("Minosoft"))
        assertTrue(text.contains("Pixel Perfection Legacy"))
        assertTrue(text.contains("Galmuri7"))
        assertTrue(text.contains("Fabric Loader"))
        assertTrue(text.contains("Lithium"))
        assertTrue(text.contains("FerriteCore"))
        assertTrue(text.contains("GNU General Public License"))
    }

    @Test
    fun `f3 overlay header shows libreblock version and protocol game version`() {
        val line = DebugFormat.gameVersion("LibreBlock 0.1-pre", "26.4", "libreblock")
        assertEquals("LibreBlock 0.1-pre (26.4/libreblock)", line)
        assertFalse(line.startsWith("Minecraft"))
    }

    @Test
    fun `bundled english language removes vanilla brand strings`() {
        val lang = IntegratedAssets.DEFAULTS[minecraft("lang/en_us.json")].readJsonObject()
        val tooltip = lang["options.darkMojangStudiosBackgroundColor.tooltip"].toString()
        assertFalse(tooltip.contains("Mojang", ignoreCase = true), tooltip)
        assertTrue(tooltip.contains("loading screen", ignoreCase = true), tooltip)
        assertEquals("LibreBlock", lang["advancements.story.root.title"])
        assertEquals("LibreBlock Server", lang["selectServer.defaultName"])
        assertEquals("Logo Banner Pattern", lang["item.minecraft.mojang_banner_pattern"])
        for ((key, value) in lang) {
            if (key.startsWith("block.minecraft.banner.mojang.")) {
                assertFalse(value.toString().contains("Mojang", ignoreCase = true), "$key=$value")
            }
        }
    }

    @Test
    fun `the test block message label is not the block name`() {
        val languages = BundledLanguages.texts("test_block.message", "block.minecraft.test_block")
        assertTrue(languages.size > 100)
        for ((language, texts) in languages) assertFalse(texts["test_block.message"] == texts["block.minecraft.test_block"], language)
        assertEquals("Message", IntegratedAssets.DEFAULTS[minecraft("lang/en_us.json")].readJsonObject()["test_block.message"])
    }

    @Test
    fun `online account button and sign-in title match without provider branding`() {
        val assets = IntegratedAssets.DEFAULT
        val files = assets.list("language").filter { it.path.endsWith(".lang") }
        val english = libreblock("language/en_us.lang")
        assertTrue(english in files)
        for (file in files) {
            val labels = assets[file].bufferedReader().use { LanguageUtil.loadLanguage(it) }
            val button = labels["main.account.button.add_microsoft"]
            if (file == english) assertEquals("Add Online Account", button)
            assertEquals(button, labels["main.account.add.microsoft.screen_title"], file.toString())
            for ((key, value) in labels) {
                if (key.startsWith("main.account.")) assertFalse(BRANDS.containsMatchIn(value), "$file: $key=$value")
            }
        }
    }

    @Test
    fun `account help advertises online and the old spelling resolves to the same action`() {
        val lines = mutableListOf<String>()
        HelpCommand.node.execute(CommandReader("help account"), CommandStack(print = { lines += it.toString() }))
        assertTrue(lines.any { it.startsWith("account add online ") })
        assertFalse(lines.any { BRANDS.containsMatchIn(it) })

        // Parse through completion so the sign-in handler is never invoked.
        fun resolve(command: String): LiteralNode {
            val stack = CommandStack()
            AccountManageCommand.node.getSuggestions(CommandReader(command), stack)
            return stack.nodes.last() as LiteralNode
        }

        val online = resolve("account add online")
        assertEquals("online", online.name)
        assertNotNull(online.executor)
        assertSame(online, resolve("account add microsoft"))
    }

    @Test
    fun `account completion hides the legacy spelling and keeps normal aliases visible`() {
        val commands = RootNode().apply { addChild(AccountManageCommand.node, QuitCommand.node) }
        fun complete(line: String) = commands.getSuggestions(line).map { it.text }

        assertEquals(setOf("offline", "online"), complete("account add ").toSet())
        assertEquals(listOf("online"), complete("account add on"))
        assertEquals(listOf("offline"), complete("account add of"))
        assertTrue(complete("account add m").isEmpty())
        assertTrue(complete("account add microsof").isEmpty())
        assertTrue("exit" in complete(""))
        assertEquals(listOf("exit"), complete("ex"))
    }

    @Test
    fun `no bundled language names a vanilla brand`() {
        val files = IntegratedAssets.DEFAULTS.list("lang").filter { it.path.endsWith(".json") }
        assertTrue(minecraft("lang/de_de.json") in files && minecraft("lang/en_ud.json") in files && libreblock("lang/en_us.json") in files, files.toString())
        files.parallelStream().forEach { file ->
            for ((key, value) in IntegratedAssets.DEFAULTS[file].readJsonObject()) {
                val text = if (file.path == "lang/en_ud.json") value.toString().unflip() else value.toString()
                assertFalse(BRANDS.containsMatchIn(text), "$file: $key=$value")
            }
        }
    }

    companion object {
        private val BRANDS = Regex("(?=[mxмマモ我微마모مמ])(?:minecraft|mojang|microsoft|xbox|майнкрафт|моджанг|майкрософт|マインクラフト|マイクラ|モヤン|マイクロソフト|我的世界|微软|微軟|마인크래프트|모장|마이크로소프트|ماينكرافت|ماینکرفت|موجانغ|موجانگ|مايكروسوفت|مایکروسافت|מיינקראפט|מיקרוסופט)", RegexOption.IGNORE_CASE) // looking at the first letter alone rules out most places
        private val FLIPPED = "ɐqɔpǝɟᵷɥᴉɾʞꞁɯuodbɹsʇnʌʍxʎzⱯᗺƆᗡƎℲ⅁HIՐꞰꞀWNOԀῸᴚSⱵ∩ΛMX⅄Z".zip("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ").toMap()

        /** Undoes util/lang/translate.py's upside_down for letters */
        private fun String.unflip() = reversed().map { FLIPPED[it] ?: it }.joinToString("")

        @JvmStatic
        @BeforeAll
        fun loadAssets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
            if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        }
    }
}
