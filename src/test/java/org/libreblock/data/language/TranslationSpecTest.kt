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

package org.libreblock.data.language

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.language.LanguageUtil.applyDeprecations
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes

class TranslationSpecTest {

    private fun format(format: String, vararg args: Any?) = PlaceholderUtil.format(format, null, false, *args).message

    @Test
    fun arguments() {
        assertEquals("A and B", format("%s and %s", "A", "B"))
        assertEquals("B A", format("%2\$s %1\$s", "A", "B"))
        assertEquals("A A B", format("%s %1\$s %s", "A", "B"))
        assertEquals("Prefix, AB again B and A lastly C and also A again!", format("Prefix, %s%2\$s again %s and %1\$s lastly %s and also %1\$s again!", "A", "B", "C"))
        assertEquals("7%", format("%1\$s%%", 7))
    }

    @Test
    fun escapes() {
        assertEquals("%s %A %%s %%B", format("%%s %%%s %%%%s %%%%%s", "A", "B"))
    }

    @Test
    fun `invalid formats show the raw text`() {
        assertEquals("hi %", format("hi %"))
        assertEquals("%s %s", format("%s %s", "A"))
        assertEquals("%0\$s", format("%0\$s", "A"))
        assertEquals("%S", format("%S", "A"))
        assertEquals("50% off", format("50% off"))
        assertEquals("%99999999999\$s", format("%99999999999\$s", "A"))
        assertEquals("%1\$%", format("%1\$%", "A"))
    }

    @Test
    fun `argument types`() {
        assertEquals("5", format("%s", 5))
        assertEquals("2.0", format("%s", 2.0))
        assertEquals("0.1", format("%s", 0.1f))
        assertEquals("1", format("%s", 1.toByte()))
        assertEquals("x", format("%s", "x"))
        assertEquals("true", format("%s", true))
        assertEquals("1.0E7", format("%s", 1.0E7))
    }

    @Test
    fun `nbt byte argument`() {
        val text = ChatComponent.of(mapOf("translate" to "x", "fallback" to "%s", "with" to listOf(mapOf("" to 1.toByte()))))
        assertEquals("1", text.message)
    }

    @Test
    fun lookup() {
        val language = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf())
        assertEquals("foo.bar", ChatComponent.of("""{"translate":"foo.bar"}""", translator = language).message)
        assertEquals("x A", ChatComponent.of("""{"translate":"foo.bar","fallback":"x %s","with":["A"]}""", translator = language).message)
    }

    @Test
    fun `arguments keep the component style`() {
        val language = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf("key" to "%s!"))
        val text = ChatComponent.of("""{"translate":"key","bold":true,"with":["A"]}""", translator = language)
        val a = (text as BaseComponent).parts.first() as TextComponent
        assertEquals("A", a.message)
        assert(FormattingCodes.BOLD in a.formatting)
    }

    private fun read(json: String) = HashMap<String, String>().also { LanguageUtil.readTranslations(json.toByteArray(), it) }

    @Test
    fun `number formats become strings`() {
        val data = read("""{"a":"%d","b":"%1${'$'}d","c":"%.2f","d":"%5.1f%%","e":"%%d","f":3,"g":true}""")
        assertEquals("%s", data["a"])
        assertEquals("%1\$s", data["b"])
        assertEquals("%s", data["c"])
        assertEquals("%s%%", data["d"])
        assertEquals("%%s", data["e"])
        assertEquals("%s", format(data["e"]!!))
        assertEquals("3", data["f"])
        assertEquals("true", data["g"])
    }

    @Test
    fun `other values fail the file`() {
        assertThrows<IllegalArgumentException> { read("""{"a":["b"]}""") }
    }

    @Test
    fun `language json is strict and has no trailing data`() {
        assertThrows<Exception> { read("""{"a":"b"} {}""") }
        assertThrows<Exception> { read("{\"a\":\"line\nbreak\"}") }
        val data = hashMapOf("r" to "1")
        data.applyDeprecations("""{"removed":["r"],"renamed":{}} {}""".toByteArray())
        assertEquals(mapOf("r" to "1"), data)
        data.applyDeprecations("{\"removed\":[\"r\"],\"renamed\":{},\"x\":\"line\nbreak\"}".toByteArray())
        assertEquals(mapOf("r" to "1"), data)
    }

    private fun assets(vararg packs: MemoryPack) = PriorityAssetsManager().apply { packs.forEach { this += it } }

    private fun pack(vararg files: Pair<String, String>, builtin: Boolean = true) = MemoryPack(files.associate { (path, data) -> "minecraft:$path" to data }, builtin)

    private val deprecated = """{"removed":["block.minecraft.grass"],"renamed":{"item.minecraft.dune_armor_trim_smithing_template.new":"item.minecraft.dune_armor_trim_smithing_template","subtitles.block.sand.wind":"subtitles.block.dry_grass.ambient"}}"""

    @Test
    fun `deprecated keys`() {
        val pack = pack(
            "lang/en_us.json" to """{"item.minecraft.dune_armor_trim_smithing_template":"Smithing Template","item.minecraft.dune_armor_trim_smithing_template.new":"Dune Armor Trim","block.minecraft.grass":"Grass","subtitles.block.sand.wind":"Windy sounds"}""",
            "lang/deprecated.json" to deprecated,
        )
        val language = LanguageUtil.loadGame("en_us", assets(pack), pack)
        assertEquals("Dune Armor Trim", language.data["item.minecraft.dune_armor_trim_smithing_template"])
        assertNull(language.data["item.minecraft.dune_armor_trim_smithing_template.new"])
        assertEquals("block.minecraft.grass", language.forceTranslate(minecraft("block.minecraft.grass")).message)
        assertEquals("Windy sounds", language.forceTranslate(minecraft("subtitles.block.dry_grass.ambient")).message)
        assertEquals("subtitles.block.sand.wind", language.forceTranslate(minecraft("subtitles.block.sand.wind")).message)
    }

    @Test
    fun `rename of an absent key deletes the new key`() {
        val pack = pack("lang/en_us.json" to """{"subtitles.block.dry_grass.ambient":"Dry"}""", "lang/deprecated.json" to deprecated)
        assertNull(LanguageUtil.loadGame("en_us", assets(pack), pack).data["subtitles.block.dry_grass.ambient"])
    }

    @Test
    fun `resource packs can not set custom menu keys`() {
        val user = pack("lang/en_us.json" to """{"menu.custom_options.x":"Pack","menu.custom_screen_info.y":"Pack","a":"Pack"}""", builtin = false)
        val builtin = pack("lang/en_us.json" to """{"menu.custom_options.x":"Built in","a":"Built in"}""")
        val data = LanguageUtil.loadGame("en_us", assets(user, builtin)).data
        assertEquals("Built in", data["menu.custom_options.x"])
        assertNull(data["menu.custom_screen_info.y"])
        assertEquals("Pack", data["a"])
    }

    @Test
    fun `unavailable language`() {
        val language = LanguageUtil.loadGame("xx_yy", assets(pack("lang/en_us.json" to """{"a":"English"}""", "lang/xx_yy.json" to """{"a":"Other"}""")))
        assertEquals("English", language.data["a"])
        assertFalse(language.rightToLeft)
    }

    @Test
    fun `selected language overrides english`() {
        val language = LanguageUtil.loadGame("he_il", assets(pack(
            "pack.mcmeta" to """{"language":{"he_il":{"region":"Israel","name":"Hebrew","bidirectional":true}}}""",
            "lang/en_us.json" to """{"a":"English","b":"Only English"}""",
            "lang/he_il.json" to """{"a":"Hebrew"}""",
        )))
        assertEquals("Hebrew", language.data["a"])
        assertEquals("Only English", language.data["b"])
        assert(language.rightToLeft)
    }
}
