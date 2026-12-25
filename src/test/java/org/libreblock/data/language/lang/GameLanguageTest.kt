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
import org.libreblock.assets.pack.FormatRange
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackFormat
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.LanguageUtil.applyDeprecations
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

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
    fun `a missing game key uses the fallback or the key, never LibreBlock's bundled strings`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        IntegratedLanguage.load("en_us")
        val language = LanguageUtil.loadSession("en_us", assets(MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"a":"A"}"""))))
        assertNull(language.template(minecraft("addServer.add")))
        assertEquals("F", language.forceTranslate(minecraft("addServer.add"), fallback = "F").message)
        assertEquals("addServer.add", language.forceTranslate(minecraft("addServer.add")).message)
        assertEquals("Play Multiplayer", language.forceTranslate(libreblock("multiplayer.title")).message)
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
    fun `a reload on assets that were unloaded meanwhile reports no missing language`() {
        val session = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        session += PriorityAssetsManager(MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"a":"EN"}""")))
        session.unload()
        var missing: String? = null
        assertNull(LanguageUtil.reload("en_us", session) { missing = it })
        assertNull(missing)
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

    private class LanguageResources(
        private val files: Map<String, String>,
        private val readFailure: Throwable? = null,
    ) : PackResources {
        override val name = "language"
        override val namespaces = setOf("minecraft")
        val reads = AtomicInteger()

        override fun root(file: String): ByteArray? = null

        override fun read(namespace: String, path: String): ByteArray? {
            reads.incrementAndGet()
            readFailure?.let { throw it }
            return files[path]?.toByteArray()
        }

        override fun list(namespace: String, directory: String) = files.keys.filter { it.startsWith("$directory/") }
    }

    private fun languageStack(vararg resources: PackResources, base: AssetsManager = MemoryPack(emptyMap())): PackStackAssetsManager {
        val packs = mutableListOf<Pack>(PackSources.vanilla { throw IllegalStateException("the vanilla pack uses the base manager") })
        resources.forEachIndexed { index, resource ->
            packs += Pack("file/lang$index", "lang$index", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME))) { resource }
        }
        return PackStackAssetsManager(base, packs).also { it.load() }
    }

    private fun languageSession(manager: PackStackAssetsManager) = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply {
        this += manager
        packs = manager
    }

    @Test
    fun `dropped keys of our own texts stay with the pack stack of a session`() {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        val manager = languageStack(base = PriorityAssetsManager().apply { this += IntegratedAssets.DEFAULTS })
        val rules = MemoryPack(mapOf("minecraft:lang/deprecated.json" to """{"removed":["commands.item.entity.set.success.single"],"renamed":{}}"""))
        try {
            assertEquals("Put %2\$s on %1\$s", LanguageUtil.loadGame("en_us", languageSession(manager), rules).data["commands.item.entity.set.success.single"])
        } finally {
            manager.unload()
        }
    }

    @Test
    fun `pack stack language read io error skips only that file`() {
        val lower = LanguageResources(mapOf("lang/en_us.json" to """{"a":"lower","c":"lower"}"""))
        val broken = LanguageResources(mapOf("lang/en_us.json" to """{"a":"broken"}"""), readFailure = IOException("disk error"))
        val upper = LanguageResources(mapOf("lang/en_us.json" to """{"a":"upper","b":"upper"}"""))
        val manager = languageStack(lower, broken, upper)
        try {
            val data = LanguageUtil.loadGame("en_us", languageSession(manager)).data
            assertEquals("upper", data["a"])
            assertEquals("upper", data["b"])
            assertEquals("lower", data["c"])
            assertEquals(1, broken.reads.get())
        } finally {
            manager.unload()
        }
    }

    @Test
    fun `pack stack language reads are sequential and non io errors propagate`() {
        val earlier = LanguageResources(mapOf("lang/en_us.json" to """{"a":"earlier"}"""), readFailure = IllegalStateException("broken pack"))
        val later = LanguageResources(mapOf("lang/en_us.json" to """{"a":"later"}"""))
        val manager = languageStack(earlier, later)
        try {
            val thrown = assertThrows(IllegalStateException::class.java) {
                LanguageUtil.loadGame("en_us", languageSession(manager))
            }
            assertEquals("broken pack", thrown.message)
            assertEquals(0, later.reads.get())
        } finally {
            manager.unload()
        }
    }

    @Test
    fun `invalid json aborts before later language copies are read`() {
        val earlier = LanguageResources(mapOf("lang/en_us.json" to """{"a":"""))
        val later = LanguageResources(mapOf("lang/en_us.json" to """{"a":"later"}"""))
        val manager = languageStack(earlier, later)
        try {
            assertThrows(Exception::class.java) {
                LanguageUtil.loadGame("en_us", languageSession(manager))
            }
            assertEquals(0, later.reads.get())
        } finally {
            manager.unload()
        }
    }

    /** Seen on servers of 1.8.9 (effects, minecarts, achievements), 1.13.2, 1.16.5 and 1.18.2 (commands, renamed things). */
    @Test
    fun `texts only older servers send are there`() {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load()
        val language = LanguageUtil.loadSession("en_us", assets(IntegratedAssets.DEFAULTS))
        val keys = listOf(
            "potion.moveSpeed", "potion.wither", "options.saturation", "entity.MinecartTNT.name", "container.minecart", "achievement.openInventory", "commands.achievement.alreadyHave", "commands.generic.double.tooBig",
            "attribute.unknown", "effect.effectNotFound", "enchantment.unknown", "entity.notFound", "commands.replaceitem.entity.failed", "commands.locate.failed", "commands.locate.invalid",
            "commands.locatebiome.invalid", "commands.locatebiome.notFound", "commands.locatebiome.success", "commands.placefeature.invalid", "commands.placefeature.success",
            "block.minecraft.grass_path", "item.minecraft.rose_red", "item.minecraft.cactus_green", "item.minecraft.dandelion_yellow", "item.minecraft.zombie_pigman_spawn_egg", "entity.minecraft.zombie_pigman",
        )
        assertEquals(emptyList<String>(), keys.filter { language.template(minecraft(it)) == null })
        assertEquals("Couldn't put Stone in slot 500", language.forceTranslate(minecraft("commands.replaceitem.entity.failed"), data = arrayOf("Stone", "500")).message)
    }
}
