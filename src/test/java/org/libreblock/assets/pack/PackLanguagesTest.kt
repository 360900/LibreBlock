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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div

class PackLanguagesTest {
    private val root: Path = Files.createTempDirectory("libreblock-languages")

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun pack(name: String, files: Map<String, String>) = DirectoryPackResources(TestPacks.directory(Files.createDirectories(root / name), files), name)

    private val vanilla by lazy {
        pack("vanilla", mapOf(
            "pack.mcmeta" to TestPacks.meta(extra = """, "language": {"de_de": {"region": "Deutschland", "name": "Deutsch"}, "ar_sa": {"region": "R", "name": "A", "bidirectional": true}, "en_us": {"region": "US", "name": "English"}}"""),
            "assets/minecraft/lang/en_us.json" to """{"a": "A", "b": "B", "menu.custom_options.title": "Vanilla"}""",
            "assets/minecraft/lang/de_de.json" to """{"a": "Ä"}""",
            "assets/minecraft/lang/ar_sa.json" to """{"a": "ا"}""",
        ))
    }

    private fun stack(vararg packs: PackResources) = PackStack(packs.mapIndexed { index, pack -> StackedPack(pack, knownNamespace = if (index == 0) "minecraft" else null) })

    @Test
    fun `selected language is applied over en_us`() {
        val stack = stack(vanilla)
        val translations = PackLanguages.load(stack, "de_de", PackLanguages.collect(listOf(vanilla)))
        assertEquals(listOf("en_us", "de_de"), translations.codes)
        assertEquals("Ä", translations.data["minecraft"]!!["a"])
        assertEquals("B", translations.data["minecraft"]!!["b"])
        assertFalse(translations.bidirectional)
        assertTrue(PackLanguages.load(stack, "ar_sa", PackLanguages.collect(listOf(vanilla))).bidirectional)
    }

    @Test
    fun `unlisted language loads en_us only`() {
        val translations = PackLanguages.load(stack(vanilla), "xx_yy", PackLanguages.collect(listOf(vanilla)))
        assertEquals(listOf("en_us"), translations.codes)
        assertEquals("A", translations.data["minecraft"]!!["a"])
        assertFalse(translations.bidirectional)
    }

    @Test
    fun `lowest declaration of a language wins`() {
        val low = pack("low", mapOf("pack.mcmeta" to TestPacks.meta(extra = """, "language": {"ab_cd": {"region": "Low", "name": "L"}}""")))
        val high = pack("high", mapOf("pack.mcmeta" to TestPacks.meta(extra = """, "language": {"ab_cd": {"region": "High", "name": "H"}}""")))
        assertEquals(LanguageInfo("Low", "L"), PackLanguages.collect(listOf(low, high))["ab_cd"])
    }

    @Test
    fun `only minecraft packs may set custom menu texts`() {
        val folder = pack("folder", mapOf("assets/minecraft/lang/en_us.json" to """{"menu.custom_options.title": "Pack", "b": "Pack"}"""))
        val translations = PackLanguages.load(stack(vanilla, folder), "en_us", PackLanguages.DEFAULT)
        assertEquals("Vanilla", translations.data["minecraft"]!!["menu.custom_options.title"])
        assertEquals("Pack", translations.data["minecraft"]!!["b"])
    }

    @Test
    fun `format conversion`() {
        val values = listOf("%d", "%2\$d", "%.2f", "%1\$.3f", "%5d", "%s", "%x")
        assertEquals(listOf("%s", "%2\$s", "%s", "%1\$s", "%s", "%s", "%x"), values.map { PackLanguages.convert(it) })
    }

    @Test
    fun `missing or invalid files fail`() {
        val empty = pack("empty", mapOf("assets/minecraft/x.txt" to ""))
        assertThrows(TranslationsMissingException::class.java) { PackLanguages.load(stack(empty), "en_us", PackLanguages.DEFAULT) }
        val invalid = pack("invalid", mapOf("assets/minecraft/lang/en_us.json" to """{"a": {"b": 1}}"""))
        assertThrows(PackMetadataException::class.java) { PackLanguages.load(stack(vanilla, invalid), "en_us", PackLanguages.DEFAULT) }
        val numbers = pack("numbers", mapOf("assets/minecraft/lang/en_us.json" to """{"a": 1, "b": true}"""))
        assertEquals("1", PackLanguages.load(stack(vanilla, numbers), "en_us", PackLanguages.DEFAULT).data["minecraft"]!!["a"])
    }

    @Test
    fun `language list defaults to en_us`() {
        assertEquals(mapOf("en_us" to LanguageInfo("US", "English")), PackLanguages.DEFAULT)
    }
}
