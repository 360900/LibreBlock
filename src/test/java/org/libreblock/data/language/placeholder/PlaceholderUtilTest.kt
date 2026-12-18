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


package org.libreblock.data.language.placeholder

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors

class PlaceholderUtilTest {

    private fun format(template: String, vararg data: Any?) = PlaceholderUtil.format(template, data = data).message

    @Test
    fun sequential() = assertEquals("A and B", format("%s and %s", "A", "B"))

    @Test
    fun indexed() = assertEquals("B A", format("%2\$s %1\$s", "A", "B"))

    @Test
    fun `indexed does not advance the counter`() = assertEquals("A A B", format("%s %1\$s %s", "A", "B"))

    @Test
    fun mixed() = assertEquals("Prefix, AB again B and A lastly C and also A again!", format("Prefix, %s%2\$s again %s and %1\$s lastly %s and also %1\$s again!", "A", "B", "C"))

    @Test
    fun escapes() = assertEquals("%s %A %%s %%B", format("%%s %%%s %%%%s %%%%%s", "A", "B"))

    @Test
    fun `leading zeros`() = assertEquals("A", format("%01\$s", "A"))

    @Test
    fun `index zero`() = assertEquals("%0\$s", format("%0\$s", "A"))

    @Test
    fun overflow() = assertEquals("%2147483648\$s", format("%2147483648\$s", "A"))

    @Test
    fun invalid() {
        for (template in arrayOf("%S", "%1\$%", "hi %", "hi %  s", "50% off")) {
            assertEquals(template, format(template, "A"))
        }
    }

    @Test
    fun `out of bounds`() = assertEquals("%s %s", format("%s %s", "A"))

    @Test
    fun `missing key is the template`() {
        val language = GameLanguage(emptyMap())
        assertEquals("hi A", language.forceTranslate(minecraft("hi %s"), "A").message)
        assertEquals("val 5", language.forceTranslate(minecraft("k"), null, false, "val %s", 5).message)
    }

    @Test
    fun arguments() {
        assertEquals("5", format("%s", 5))
        assertEquals("2.0", format("%s", 2.0))
        assertEquals("0.1", format("%s", 0.1f))
        assertEquals("null", format("%s", null))
        assertEquals("1.0E7", format("%s", 1.0E7))
        assertEquals("NaN", format("%s", Double.NaN))
        assertEquals("-Infinity", format("%s", Float.NEGATIVE_INFINITY))
    }

    @Test
    fun `json and nbt booleans`() {
        assertEquals("true", ChatComponent.of(mapOf("translate" to "missing.%s", "with" to listOf(true))).message.removePrefix("missing."))
        assertEquals("1", ChatComponent.of(mapOf("translate" to "missing.%s", "with" to listOf(1.toByte()))).message.removePrefix("missing."))
    }

    @Test
    fun `component fallback and numbers`() {
        assertEquals("val 5", ChatComponent.of(mapOf("translate" to "no.such.key", "fallback" to "val %s", "with" to listOf(5)), GameLanguage(emptyMap())).message)
        assertEquals("2.0|0.1", ChatComponent.of(mapOf("translate" to "%s|%s", "with" to listOf(2.0, 0.1f))).message)
    }

    @Test
    fun `plain string formatting`() {
        val language = GameLanguage(mapOf("k" to "%x"))
        assertEquals("Format error: %x", language.formatPlain("k", "abc"))
        assertEquals("Format error: %d", language.formatPlain("%d", "abc"))
        assertEquals("a b", GameLanguage(mapOf("k" to "%s %s")).formatPlain("k", "a", "b"))
        assertEquals("Format error: %x", language.formatPlain(minecraft("k"), "abc"))
        assertEquals("Format error: %d", language.formatPlain(minecraft("%d"), "abc"))
    }

    @Test
    fun `plain string formatting agrees with the default for empty and libreblock keys`() {
        val language = GameLanguage(mapOf(
            "" to "empty",
            "libreblock:key" to "brand",
            "k" to "%s",
        ))
        val default = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null
            override fun template(key: ResourceLocation?) = language.template(key)
        }
        for (key in listOf<ResourceLocation?>(null, ResourceLocation.of(""), minecraft("k"), ResourceLocation.of("libreblock:key"), ResourceLocation.of("libreblock:"))) {
            assertEquals(default.formatPlain(key, "A"), language.formatPlain(key, "A"), "key $key")
        }
        for (key in listOf("", "k", "libreblock:key", "libreblock:")) {
            assertEquals(default.formatPlain(ResourceLocation.of(key), "A"), language.formatPlain(key, "A"), "key $key")
        }
        assertEquals("", language.formatPlain(null))
        assertEquals("empty", language.formatPlain(minecraft("")))
        assertEquals("libreblock:key", language.formatPlain(ResourceLocation.of("libreblock:key")))
        assertEquals("libreblock:key", language.formatPlain("libreblock:key"))
    }

    @Test
    fun `invalid template is one literal piece with legacy codes`() {
        val result = PlaceholderUtil.format("§a50% off", null, false, "A")
        val piece = result as TextComponent
        assertEquals("50% off", piece.message)
        assertEquals("§a50% off", piece.plain)
        assertEquals(ChatColors.GREEN, piece.color)
    }
}
