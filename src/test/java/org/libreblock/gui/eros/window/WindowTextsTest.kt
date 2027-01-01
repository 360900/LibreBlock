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

package org.libreblock.gui.eros.window

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WindowTextsTest {
    @TempDir
    lateinit var home: File
    private val title = CRASHED

    private fun options(text: String) = home.resolve("options.txt").writeText(text)

    private fun choose(locale: String = "en-US", readable: (WindowTexts) -> Boolean = { true }) = WindowTexts.choose(home, Locale.forLanguageTag(locale), readable)

    @Test
    fun `the language of the options comes first, then that of the system`() {
        assertEquals("LibreBlock ist abgestürzt.", choose("de-DE")[title])
        options("version:4000\nfov:0.0\n")
        assertEquals("LibreBlock ist abgestürzt.", choose("de-DE")[title])
        options("version:4000\nlang:ja_jp\nfov:0.0\n")
        assertEquals("LibreBlockがクラッシュしました。", choose("de-DE")[title])
        options("lang:DE_de\r\n")
        assertEquals("LibreBlock ist abgestürzt.", choose()[title])
        options("lang:en_us\n")
        assertSame(WindowTexts.ENGLISH, choose("de-DE"))
    }

    @Test
    fun `a file that can not be read, an unknown language and one without letters on this system are no obstacle`() {
        home.resolve("options.txt").mkdirs()
        assertEquals("LibreBlock ist abgestürzt.", choose("de-DE")[title])
        assertNull(WindowTexts.chosen(null))
        home.resolve("options.txt").delete()
        for (code in listOf("xx_yy", "../../secret", "en_au")) {
            options("lang:$code\n")
            assertSame(WindowTexts.ENGLISH, choose("de-DE"), code)
        }
        options("lang:ar_sa\n")
        assertTrue(choose().rightToLeft)
        assertSame(WindowTexts.ENGLISH, choose { false })
    }

    @Test
    fun `languages of the system`() {
        val codes = codes() + listOf("en_us", "en_gb")
        val expected = mapOf(
            "de-AT" to "de_at", "de-LU" to "de_de", "en-IN" to "en_us", "en-GB" to "en_gb", "nb-NO" to "no_no", "nn-NO" to "nn_no", "sr-RS" to "sr_sp", "sr-Latn-RS" to "sr_cs",
            "zh-CN" to "zh_cn", "zh-SG" to "zh_cn", "zh-TW" to "zh_tw", "zh-HK" to "zh_hk", "zh-MO" to "zh_hk", "zh-Hant" to "zh_tw", "ja" to "ja_jp", "pt-AO" to "pt_pt",
            "ar-EG" to "ar_sa", "he-IL" to "he_il", "id-ID" to "id_id", "be-Latn-BY" to "be_latn", "bar" to "bar", "zu-ZA" to "en_us", "und" to "en_us", "fr-BE" to "fr_fr",
        )
        for ((tag, code) in expected) assertEquals(code, WindowTexts.system(Locale.forLanguageTag(tag), codes.toSet()), tag)
    }

    @Test
    fun `a missing text is English, places are filled`() {
        assertEquals("LibreBlock can not be started: a %1\$s b", WindowTexts.ENGLISH["crash.restart.failed", "a %1\$s b"])
        assertEquals("not a key", WindowTexts.ENGLISH["not a key"])
        for (code in codes()) assertEquals(WindowTexts.ENGLISH.all.size, of(code, home).all.size, code)
    }

    @Test
    fun `every language of the game has the texts, with the same places`() {
        val place = Regex("%.{0,3}")
        fun read(code: String) = File("src/main/resources/assets/libreblock/language/$code.lang").takeIf { it.exists() }?.readLines().orEmpty()
            .filter { it.startsWith("libreblock:crash.") }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val english = read("en_us")
        assertTrue(english.size > 30)
        for (code in codes()) {
            val texts = read(code)
            for (key in listOf(CRASHED, "crash.unwritable")) assertTrue("libreblock:$key" in texts, "$code $key")
            assertEquals(emptySet(), texts.keys - english.keys, code)
            for ((key, text) in texts) {
                assertFalse(text.isBlank(), "$code $key")
                assertEquals(place.findAll(english.getValue(key)).count(), place.findAll(text).count(), "$code $key")
                assertEquals("%1\$s" in english.getValue(key), "%1\$s" in text, "$code $key")
            }
        }
    }

    companion object {
        private const val CRASHED = "crash.unknown"
        private val ENGLISH = setOf("en_us", "en_au", "en_ca", "en_gb", "en_nz")

        /** The texts in the language [code], chosen in [home]. */
        fun of(code: String, home: File): WindowTexts {
            home.resolve("options.txt").writeText("lang:$code\n")
            return WindowTexts.choose(home) { true }
        }

        /** Those that are not English. */
        fun codes() = File("src/main/resources/assets_defaults/minecraft/lang").list()!!.map { it.removeSuffix(".json") }.filter { it !in ENGLISH }.sorted()
    }
}
