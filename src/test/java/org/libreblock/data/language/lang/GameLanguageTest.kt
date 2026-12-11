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


package org.libreblock.data.language.lang

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.LanguageUtil.applyDeprecations
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

class GameLanguageTest {

    class MemoryPack(private val files: Map<String, String>, override val builtin: Boolean = true) : AssetsManager {
        override val loaded = true

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation) = files[path.toString()]?.let { ByteArrayInputStream(it.toByteArray()) }
        override val namespaces get() = files.keys.mapTo(HashSet()) { it.substringBefore(':') }
        override fun list(directory: String) = files.keys.map { ResourceLocation.of(it) }.filter { it.path.startsWith("$directory/") }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation) = if (path.toString() in files) this else null
    }

    private fun assets(vararg packs: AssetsManager) = PriorityAssetsManager().apply { packs.forEach { this += it } }

    private fun meta(vararg languages: String) = "minecraft:pack.mcmeta" to languages.joinToString(",", """{"language":{""", "}}")

    @Test
    fun `lower pack keeps its language metadata`() {
        val high = MemoryPack(mapOf(meta(""""xx_yy":{"name":"High","region":"Y","bidirectional":true}""")))
        val low = MemoryPack(mapOf(meta(""""xx_yy":{"name":"Low","region":"Y","bidirectional":false}""")))
        assertEquals(LanguageInfo("Low", "Y", false), assets(high, low).languages()["xx_yy"])
    }

    @Test
    fun `malformed language section is skipped`() {
        val bad = MemoryPack(mapOf(meta(""""xx_yy":{"name":"","region":"Y"}""", """"aa_bb":{"name":"A","region":"B"}""")))
        val good = MemoryPack(mapOf(meta(""""cc_dd":{"name":"C","region":"D"}""")))
        assertEquals(mapOf("cc_dd" to LanguageInfo("C", "D")), assets(bad, good).languages())
    }

    @Test
    fun `selected language on top of en_us`() {
        val pack = MemoryPack(mapOf(
            meta(""""de_de":{"name":"Deutsch","region":"Deutschland"}"""),
            "minecraft:lang/en_us.json" to """{"a":"EN","b":"EN2"}""",
            "minecraft:lang/de_de.json" to """{"a":"DE"}""",
        ))
        val language = LanguageUtil.loadSession("de_de", assets(pack))
        assertEquals("DE", language.forceTranslate(minecraft("a")).message)
        assertEquals("EN2", language.forceTranslate(minecraft("b")).message)
        assertEquals("c", language.forceTranslate(minecraft("c")).message)
    }

    @Test
    fun `non vanilla packs can not replace custom option texts`() {
        val user = MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"menu.custom_options.foo":"X","menu.custom_screen_info":"Y","other":"Z"}"""), builtin = false)
        val vanilla = MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"menu.custom_screen_info":"V"}"""))
        val data = LanguageUtil.loadGame("en_us", assets(user, vanilla)).data
        assertNull(data["menu.custom_options.foo"])
        assertEquals("V", data["menu.custom_screen_info"])
        assertEquals("Z", data["other"])
    }

    @Test
    fun `format specifiers are normalized on load`() {
        val data = HashMap<String, String>()
        LanguageUtil.readTranslations("""{"k":"%d %1${'$'}d %.2f %1${'$'}5.2f %%d %-5d %D"}""".toByteArray(), data)
        assertEquals("%s %1\$s %s %1\$s %%s %-5d %D", data["k"])
    }

    @Test
    fun `primitive values are read as text`() {
        val data = HashMap<String, String>()
        LanguageUtil.readTranslations("""{"a":1.50,"b":true,"c":false,"d":12}""".toByteArray(), data)
        assertEquals(mapOf("a" to "1.50", "b" to "true", "c" to "false", "d" to "12"), data)
        assertThrows(IllegalArgumentException::class.java) { LanguageUtil.readTranslations("""{"a":null}""".toByteArray(), HashMap()) }
        assertThrows(IllegalArgumentException::class.java) { LanguageUtil.readTranslations("""{"a":[]}""".toByteArray(), HashMap()) }
    }

    @Test
    fun `deprecated rules`() {
        val data = hashMapOf("r" to "1", "old" to "2", "new" to "3", "target" to "4")
        data.applyDeprecations("""{"removed":["r"],"renamed":{"old":"new","absent":"target"}}""".toByteArray())
        assertEquals(mapOf("new" to "2"), data)
    }

    @Test
    fun `deprecated rules come from the jar only`() {
        val jar = MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"a":"1","b":"2"}""", "minecraft:lang/deprecated.json" to """{"removed":["a"],"renamed":{}}"""))
        val user = MemoryPack(mapOf("minecraft:lang/deprecated.json" to """{"removed":["b"],"renamed":{}}"""), builtin = false)
        assertEquals(mapOf("b" to "2"), LanguageUtil.loadGame("en_us", assets(user, jar), jar).data)
    }

    @Test
    fun `unknown selected language only loads en_us`() {
        assertEquals(listOf("en_us"), LanguageUtil.stack("zz_zz", mapOf("en_us" to LanguageUtil.ENGLISH)))
        val pack = MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"a":"EN"}""", "minecraft:lang/zz_zz.json" to """{"a":"ZZ"}"""))
        val language = LanguageUtil.loadGame("zz_zz", assets(pack))
        assertEquals("EN", language.data["a"])
        assertFalse(language.rightToLeft)
    }

    @Test
    fun `missing translation files keep the previous language`() {
        val pack = MemoryPack(mapOf(meta(""""zz_zz":{"name":"Z","region":"Z","bidirectional":true}"""), "minecraft:lang/en_us.json" to """{"a":"EN"}"""))
        assertEquals(listOf("en_us", "zz_zz"), LanguageUtil.stack("zz_zz", assets(pack).languages()))
        var missing: String? = null
        assertNull(LanguageUtil.reload("zz_zz", assets(pack)) { missing = it })
        assertEquals("zz_zz", missing)
    }

    @Test
    fun `invalid translation file aborts the reload`() {
        val pack = MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"a":"EN",}"""))
        var missing: String? = null
        assertNull(LanguageUtil.reload("en_us", assets(pack)) { missing = it })
        assertNull(missing)
    }

    @Test
    fun `empty file counts as found`() {
        val pack = MemoryPack(mapOf(meta(""""zz_zz":{"name":"Z","region":"Z"}"""), "minecraft:lang/en_us.json" to """{"a":"EN"}""", "test:lang/zz_zz.json" to "{}"))
        assertEquals("EN", LanguageUtil.loadGame("zz_zz", assets(pack)).data["a"])
    }

    @Test
    fun `selector labels`() {
        assertEquals("English (US)", LanguageUtil.ENGLISH.toString())
    }
}
