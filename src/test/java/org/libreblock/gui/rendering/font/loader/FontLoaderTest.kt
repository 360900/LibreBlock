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


package org.libreblock.gui.rendering.font.loader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.FormatRange
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackFormat
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.pack.ResourceFilter
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontOptions
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertFailsWith

class FontLoaderTest {
    private val missing = EmptyCodeRenderer(6.0f)

    private fun font(id: String) = ResourceLocation.of(id)

    private fun pack(vararg fonts: Pair<String, String>) = MemoryPack(fonts.associate { (id, json) -> font(id).let { "${it.namespace}:font/${it.path}.json" } to json })

    private fun space(vararg advances: Pair<String, Number>) = advances.joinToString(",", """{"type":"space","advances":{""", "}}") { (char, advance) -> "\"$char\":$advance" }

    private fun reference(id: String, filter: String = "") = """{"type":"reference","id":"$id"${if (filter.isEmpty()) "" else ",\"filter\":$filter"}}"""

    private fun providers(vararg providers: String) = providers.joinToString(",", """{"providers":[""", "]}")

    private fun build(entry: FontLoader.Entry): FontType {
        if (entry.data["fail"] == true) throw IOException("Missing texture")
        return EmptyFontType(EmptyFontType.load(entry.data))
    }

    private fun resolve(vararg packs: MemoryPack): Map<ResourceLocation, Font> {
        val assets = PriorityAssetsManager().apply { packs.forEach { this += it } }
        return FontLoader.resolveFonts(FontLoader.definitions(assets), null, emptySet(), missing, ::build)
    }

    @Test
    fun `fonts that name the same provider share one`() {
        val shared = space("a" to 7)
        val filtered = shared.dropLast(1) + ""","filter":{"uniform":true}}"""
        val assets = PriorityAssetsManager().apply { this += pack("test:f" to providers(shared), "test:g" to providers(space("b" to 3), shared), "test:h" to providers(filtered)) }
        val built = AtomicInteger()
        val fonts = FontLoader.resolveFonts(FontLoader.definitions(assets), null, setOf(FontOptions.UNIFORM), missing) { built.incrementAndGet(); build(it) }
        assertEquals(2, built.get())
        for (id in listOf("test:f", "test:g", "test:h")) assertEquals(7.0f, fonts[font(id)]!!['a'.code].advance, id)
    }

    @Test
    fun `packs concatenate their providers, the highest first`() {
        val high = pack("test:f" to providers(space("a" to 7)))
        val low = pack("test:f" to providers(space("a" to 3, "b" to 4)))
        val font = resolve(high, low)[font("test:f")]!!
        assertEquals(7.0f, font['a'.code].advance)
        assertEquals(4.0f, font['b'.code].advance)
        assertEquals(missing, font['c'.code])
    }

    @Test
    fun `referenced filters override the imported ones`() {
        val pack = pack(
            "test:a" to providers(reference("test:b", """{"uniform":true}""")),
            "test:b" to """{"providers":[{"type":"space","advances":{"a":1},"filter":{"uniform":false,"jp":true}}]}""",
        )
        assertEquals(mapOf(FontOptions.UNIFORM to true, FontOptions.JAPANESE_VARIANTS to true), resolve(pack)[font("test:a")]!!.providers.single().filter)
    }

    @Test
    fun `reference cycles fail`() {
        val fonts = resolve(pack(
            "test:a" to providers(reference("test:b")),
            "test:b" to providers(reference("test:a")),
            "test:c" to providers(reference("test:c")),
            "test:d" to providers(space("d" to 1), reference("test:a")),
            "test:e" to providers(reference("test:missing")),
        ))
        for (id in arrayOf("test:a", "test:b", "test:c", "test:d", "test:e")) assertFalse(font(id) in fonts, id)
    }

    @Test
    fun `references expand in place`() {
        val fonts = resolve(pack(
            "test:a" to providers(space("x" to 1), reference("test:b"), space("y" to 3)),
            "test:b" to providers(space("x" to 2, "y" to 2)),
        ))
        val font = fonts[font("test:a")]!!
        assertEquals(1.0f, font['x'.code].advance)
        assertEquals(2.0f, font['y'.code].advance)
        assertEquals(3, font.providers.size)
    }

    @Test
    fun `invalid files of one pack are skipped`() {
        val high = pack("test:f" to providers("""{"type":"bitmap","file":"test:a.png","height":8,"ascent":9,"chars":["a"]}"""))
        val middle = pack("test:f" to providers("""{"type":"unihex","hex_file":"test:a.zip","size_overrides":[{"from":"a","to":"a","left":0,"right":1}]}"""))
        val broken = pack("test:f" to """{"providers":[""", "test:g" to """{"providers":""")
        val low = pack("test:f" to providers(space("a" to 5)))
        val fonts = resolve(high, middle, broken, low)
        assertEquals(5.0f, fonts[font("test:f")]!!['a'.code].advance)
        assertEquals(emptyList<FontProvider>(), fonts[font("test:g")]?.providers)
    }

    @Test
    fun `ragged bitmap rows skip the file and warn once`() {
        val ragged = providers("""{"type":"bitmap","file":"test:a.png","ascent":7,"chars":["ab","c"]}""")
        val high = pack("test:ragged" to ragged)
        val low = pack("test:ragged" to providers(space("a" to 5)))
        repeat(2) { assertEquals(5.0f, resolve(high, low)[font("test:ragged")]!!['a'.code].advance) }

        val data = ragged.toByteArray()
        val error = assertFailsWith<FontCodecException> { FontLoader.parse(data) }
        assertEquals("Chars rows differ in length", error.message)
        assertFalse(FontLoader.skipped(font("test:ragged"), data, error))
        assertTrue(FontLoader.skipped(font("test:ragged"), ragged.replace("\"c\"", "\"d\"").toByteArray(), error))
    }

    @Test
    fun `unknown filter options and types are invalid`() {
        val fonts = resolve(pack(
            "test:a" to """{"providers":[{"type":"space","advances":{},"filter":{"other":true}}]}""",
            "test:b" to """{"providers":[{"type":"legacy_unicode"}]}""",
            "test:c" to providers(space("ab" to 1)),
        ))
        for (id in arrayOf("test:a", "test:b", "test:c")) assertEquals(emptyList<FontProvider>(), fonts[font(id)]?.providers, id)
    }

    @Test
    fun `malformed json is strict and has no trailing data`() {
        for (json in listOf("""{"providers":[]} {}""", "{\"providers\":[],\"x\":\"line\nbreak\"}")) {
            assertFailsWith<FontCodecException> { FontLoader.parse(json.toByteArray()) }
        }
        val json = """{"providers":[]} {}"""
        val pack = pack("test:f" to json)
        assertEquals(emptyList<FontProvider>(), resolve(pack)[font("test:f")]?.providers)
    }

    @Test
    fun `unreadable font definition copies are skipped`() {
        val lower = resources(mapOf("font/test.json" to providers(space("a" to 3))))
        val broken = resources(mapOf("font/test.json" to providers(space("a" to 7)), "font/default.json" to providers(space(" " to 8))), IOException("disk error"))
        val upper = resources(mapOf("font/test.json" to providers(space("b" to 4))))
        val metadata = PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME))
        val packs = mutableListOf<Pack>(PackSources.vanilla { throw IllegalStateException("base") })
        listOf("lower" to lower, "broken" to broken, "upper" to upper).forEach { (name, resource) ->
            packs += Pack("file/$name", name, PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { resource }
        }
        val base = MemoryPack(mapOf("minecraft:font/default.json" to providers(space(" " to 4))))
        val manager = PackStackAssetsManager(base, packs).apply { load() }
        try {
            val fonts = FontLoader.resolveFonts(FontLoader.definitions(manager), null, emptySet(), missing) { EmptyFontType(EmptyFontType.load(it.data)) }
            val font = fonts[font("test")]!!
            assertEquals(3.0f, font['a'.code].advance)
            assertEquals(4.0f, font['b'.code].advance)
            assertEquals(4.0f, fonts[font("default")]!![' '.code].advance)
        } finally {
            manager.unload()
        }
    }

    private class FailingResources(private val files: Map<String, String>, private val readFailure: IOException? = null) : org.libreblock.assets.pack.PackResources {
        override val name = "font"
        override val namespaces = setOf("minecraft")
        override fun root(file: String): ByteArray? = null
        override fun read(namespace: String, path: String): ByteArray? {
            if (readFailure != null && path in files) throw readFailure
            return files[path]?.toByteArray()
        }
        override fun list(namespace: String, directory: String) = files.keys.filter { it.startsWith("$directory/") }
    }

    private fun resources(files: Map<String, String>, readFailure: IOException? = null) = FailingResources(files, readFailure)

    @Test
    fun `failed providers fail the font and its references`() {
        val fonts = resolve(pack(
            "test:a" to providers(space("a" to 1), """{"type":"space","advances":{},"fail":true}"""),
            "test:b" to providers(reference("test:a")),
            "test:c" to providers(space("c" to 1)),
        ))
        assertFalse(font("test:a") in fonts)
        assertFalse(font("test:b") in fonts)
        assertTrue(font("test:c") in fonts)
    }

    /** The first provider of a code point has to load whatever its filter says, the space only when it is active */
    @Test
    fun `a glyph that fails to load fails the reload`() {
        fun load(options: Set<FontOptions>, vararg providers: String) = FontLoader.resolveFonts(FontLoader.definitions(PriorityAssetsManager().apply { this += pack("test:a" to providers(*providers), "test:b" to providers(space("x" to 1))) }), null, options, missing) { entry ->
            val type = build(entry)
            if (entry.data["broken"] != true) type else object : FontType {
                override val codePoints get() = type.codePoints
                override fun get(codePoint: Int) = throw IOException("Broken glyph")
            }
        }
        fun broken(char: String, filter: String = "{}") = """{"type":"space","advances":{"$char":3},"broken":true,"filter":$filter}"""
        val hiding = """{"type":"space","advances":{" ":4,"a":5},"filter":{"uniform":false}}"""
        assertFailsWith<IllegalStateException> { load(emptySet(), broken("a", """{"uniform":true}""")) }
        assertFailsWith<IllegalStateException> { load(emptySet(), broken(" ")) }
        assertEquals(setOf(font("test:a"), font("test:b")), load(emptySet(), broken(" ", """{"uniform":true}""")).keys)
        for (char in listOf(" ", "a")) {
            assertEquals(5.0f, load(emptySet(), hiding, broken(char))[font("test:a")]!!['a'.code].advance)
            assertFailsWith<IllegalStateException> { load(setOf(FontOptions.UNIFORM), hiding, broken(char)) }
        }
    }

    @Test
    fun `force unicode font replaces our default bitmap sheets with the unifont`() {
        fun file(name: String) = FontLoaderTest::class.java.getResourceAsStream("/assets_defaults/minecraft/font/$name.json")!!.readBytes().decodeToString()
        val assets = PriorityAssetsManager().apply { this += pack("minecraft:default" to file("default"), "minecraft:include/space" to file("include/space"), "minecraft:include/default" to file("include/default"), "minecraft:include/unifont" to providers(space("A" to 9, "Ж" to 9))) }
        val font = FontLoader.resolveFonts(FontLoader.definitions(assets), null, emptySet(), missing) { entry ->
            if (entry.factory !== BitmapFontType) return@resolveFonts build(entry)
            val chars = (entry.data["chars"] as List<*>).joinToString("")
            EmptyFontType.of(*chars.codePoints().filter { it != 0 }.toArray().map { it to 5.0f }.toTypedArray())
        }[font("minecraft:default")]!!
        assertEquals(5.0f, font['A'.code].advance)
        font.update(setOf(FontOptions.UNIFORM))
        assertEquals(9.0f, font['A'.code].advance)
        assertEquals(9.0f, font['Ж'.code].advance)
    }

    private fun bitmap(texture: String, other: String = "x") = MemoryPack(mapOf(
        "minecraft:font/default.json" to providers("""{"type":"bitmap","file":"minecraft:font/ascii.png","ascent":7,"chars":["a"]}"""),
        "minecraft:textures/font/ascii.png" to texture,
        "minecraft:textures/block/stone.png" to other,
    ))

    private fun key(vararg packs: MemoryPack) = FontLoader.key(PriorityAssetsManager().apply { packs.forEach { this += it } })

    @Test
    fun `the key covers the definitions and the files the providers read`() {
        assertEquals(key(bitmap("glyphs")), key(bitmap("glyphs")))
        assertEquals(key(bitmap("glyphs", other = "a")), key(bitmap("glyphs", other = "b")))
        assertNotEquals(key(bitmap("glyphs")), key(bitmap("other glyphs")))
        assertNotEquals(key(bitmap("glyphs")), key(pack("minecraft:default" to providers(space("a" to 7))), bitmap("glyphs")))
        assertNotEquals(key(pack("minecraft:default" to providers(space("a" to 7)))), key(pack("minecraft:default" to providers(space("a" to 8)))))
    }

    private fun sheet(file: String, chars: String = "ab", height: Int = 8) = """{"type":"bitmap","file":"minecraft:font/$file.png","height":$height,"ascent":7,"chars":["$chars"]}"""

    private fun files(vararg files: Pair<String, String>, builtin: Boolean = true) = MemoryPack(files.associate { (path, data) -> "minecraft:$path" to data }, builtin)

    private val ours = files("font/letters.json" to providers(sheet("ours_0"), sheet("ours_1")), "textures/font/ours_0.png" to "0", "textures/font/ours_1.png" to "1")
    private val game = files("font/letters.json" to providers(sheet("european"), sheet("accented", height = 12), space("c" to 4), sheet("ascii")), "textures/font/european.png" to "e", "textures/font/accented.png" to "c", "textures/font/ascii.png" to "a")

    /** The sheets of the font in the order of their providers, by file name; a space provider is a dash */
    private fun order(assets: AssetsManager) = FontLoader.definitions(assets)[font("letters")]!!.map { (it.data["file"] as String?)?.removePrefix("minecraft:font/")?.removeSuffix(".png") ?: "-" }

    private fun order(vararg packs: MemoryPack) = order(PriorityAssetsManager().apply { packs.forEach { this += it } })

    @Test
    fun `a sheet of a user pack goes before our letters with the measures of the game`() {
        val lowest = listOf("european", "accented", "-", "ascii")
        assertEquals(listOf("ours_0", "ours_1") + lowest, order(ours, game))

        assertEquals(listOf("ascii", "ours_0", "ours_1", "european", "accented", "-"), order(files("textures/font/ascii.png" to "pack", builtin = false), ours, game))
        val both = files("textures/font/ascii.png" to "pack", "textures/font/accented.png" to "pack", builtin = false)
        assertEquals(listOf("accented", "ascii", "ours_0", "ours_1", "european", "-"), order(both, ours, game))
        val accented = FontLoader.definitions(PriorityAssetsManager().apply { listOf(both, ours, game).forEach { this += it } })[font("letters")]!!.first()
        assertEquals(12, BitmapFontType.parse(accented.data).height)

        // bundled packs, packs below ours and other files change nothing
        assertEquals(listOf("ours_0", "ours_1") + lowest, order(files("textures/font/ascii.png" to "bundled"), ours, game))
        assertEquals(listOf("ours_0", "ours_1") + lowest, order(ours, game, files("textures/font/ascii.png" to "pack", builtin = false)))
        assertEquals(listOf("ours_0", "ours_1") + lowest, order(files("textures/font/ours_1.png" to "pack", "textures/block/stone.png" to "pack", builtin = false), ours, game))
        assertEquals(lowest, order(files("textures/font/ascii.png" to "pack", builtin = false), game))
    }

    @Test
    fun `a user pack with its own definition keeps the order of the packs`() {
        val cut = files("font/letters.json" to providers(sheet("ascii", "a")), "textures/font/ascii.png" to "pack", builtin = false)
        assertEquals(listOf("ascii", "ours_0", "ours_1", "european", "accented", "-", "ascii"), order(cut, ours, game))
        val icons = files("font/letters.json" to providers(sheet("icons", "x")), "textures/font/icons.png" to "i", "textures/font/ascii.png" to "pack", builtin = false)
        assertEquals(listOf("icons", "ascii", "ours_0", "ours_1", "european", "accented", "-"), order(icons, ours, game))
        val other = files("font/icons.json" to providers(sheet("ascii", "a")), "textures/font/ascii.png" to "pack", builtin = false)
        assertEquals(listOf("ascii", "ours_0", "ours_1", "european", "accented", "-"), order(other, ours, game))
    }

    @Test
    fun `sheets and definitions hidden by a pack filter are not taken from the packs below`() {
        val metadata = PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME))
        fun order(filter: String?): List<String>? {
            val hiding = if (filter == null) metadata else PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME), filter = ResourceFilter(listOf(null to Regex(filter))))
            val packs = listOf(
                PackSources.vanilla { throw IllegalStateException("base") },
                Pack("file/sheet", "sheet", PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { resources(mapOf("textures/font/ascii.png" to "pack")) },
                Pack("file/filter", "filter", PackSource.FOLDER, false, PackPosition.TOP, false, null, hiding) { resources(emptyMap()) },
            )
            val manager = PackStackAssetsManager(PriorityAssetsManager(ours, game), packs).apply { load() }
            try {
                return if (FontLoader.definitions(manager).isEmpty()) null else order(manager)
            } finally {
                manager.unload()
            }
        }
        assertEquals(listOf("ascii", "ours_0", "ours_1", "european", "accented", "-"), order(null as String?))
        assertEquals(listOf("ours_0", "ours_1", "european", "accented", "-", "ascii"), order("textures/font/ascii.png"))
        assertEquals(null, order("font/letters.json"))
    }

    /** A pack can hold the very picture of the game, which looks different from no pack as our letters give way */
    @Test
    fun `the key changes with the pack that supplies a sheet`() {
        assertNotEquals(key(ours, game), key(files("textures/font/ascii.png" to "a", builtin = false), ours, game))
        assertEquals(key(ours, game), key(files("textures/font/other.png" to "a", builtin = false), ours, game))
    }
}
