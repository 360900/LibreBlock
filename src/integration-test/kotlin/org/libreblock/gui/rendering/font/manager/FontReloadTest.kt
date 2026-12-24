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

package org.libreblock.gui.rendering.font.manager

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import it.unimi.dsi.fastutil.ints.IntSet
import it.unimi.dsi.fastutil.ints.IntSets
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.font.loader.FontLoader
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.renderer.code.RasterizedCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.LazyGlyph
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontOptions
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.font.types.truetype.TrueTypeFontType
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.font.FontCompressions
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyFontTextureArray
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.textures.TextureDump
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.concurrent.Executor
import javax.imageio.ImageIO

/** Fonts are rebuilt from the pack stack after it changes. */
@Test(groups = ["font"])
class FontReloadTest {

    /** A bitmap sheet of 8 by 8 cells, cell i opaque in its first widths[i] columns */
    private fun png(vararg widths: Int): ByteArray {
        val image = BufferedImage(8 * widths.size, 8, BufferedImage.TYPE_INT_ARGB)
        for ((cell, width) in widths.withIndex()) for (x in 0 until width) for (y in 0 until 8) image.setRGB(cell * 8 + x, y, -1)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun bitmap(file: String, chars: String) = """{"providers":[{"type":"bitmap","file":"minecraft:font/$file.png","ascent":7,"chars":["$chars"]}]}"""

    private fun context(stack: PackStackAssetsManager): RenderContext {
        val session = SessionTestUtil.createSession()
        session::assets.forceSet(SessionAssetsManager(AssetsManagerProperties(PackProperties(session.version.packFormat))).apply { this += stack })
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        return context
    }

    private fun create(): Triple<RenderContext, PackStackAssetsManager, Pack> {
        val vanilla = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), bitmap("sheet", "ab"))
            push("textures/font/sheet.png".toResourceLocation(), png(4, 2))
        }
        val user = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), bitmap("override", "a"))
            push("textures/font/override.png".toResourceLocation(), png(7))
        }
        val vanillaPack = PackSources.vanilla { AssetsManagerPackResources(vanilla) }
        val userPack = Pack("user", "user", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { AssetsManagerPackResources(user, "user") }
        val stack = PackStackAssetsManager(vanilla, listOf(vanillaPack)).apply { load(null) }
        val context = context(stack)
        context.font = FontManager.create(context, SimpleLatch(0))
        return Triple(context, stack, userPack)
    }

    private fun reload(context: RenderContext) = context.font.use(context, context.font.build(context, context.environment.assets))

    fun `a pack overriding one glyph is drawn after the reload`() {
        val (context, stack, user) = create()
        val before = context.font.default['a'.code] as TextureGlyph
        assertEquals(before.advance, 5.0f)

        stack.reload(listOf(stack.packs.first(), user))
        reload(context)

        val after = context.font.default['a'.code] as TextureGlyph
        assertEquals(after.advance, 8.0f)
        assertNotSame(after.texture, before.texture)
        assertNotNull(after.texture.renderData, "the rebuilt glyph page was not uploaded")
        assertEquals(context.font.default['b'.code]!!.advance, 3.0f)

        stack.reload(listOf(stack.packs.first()))
        reload(context)
        assertEquals(context.font.default['a'.code]!!.advance, 5.0f)
    }

    /** A sheet of one row, cell i of [cell] by [cell] pixels opaque in its first widths[i] eighths */
    private fun sheet(cell: Int, vararg widths: Int): ByteArray {
        val image = BufferedImage(cell * widths.size, cell, BufferedImage.TYPE_INT_ARGB)
        for ((index, width) in widths.withIndex()) for (x in 0 until width * cell / 8) for (y in 0 until cell) image.setRGB(index * cell + x, y, -1)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    /** The game's fonts under ours, as in the client: a pack that only holds pictures under the game's names replaces our letters while it is selected, whatever its resolution */
    fun `sheets of a pack under the names of the game replace our letters`() {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load(null)
        fun provider(file: String, chars: String, height: Int = 8, ascent: Int = 7) = """{"type":"bitmap","file":"minecraft:font/$file.png","height":$height,"ascent":$ascent,"chars":["$chars"]}"""
        val game = MemoryAssetsManager().apply {
            push("font/include/default.json".toResourceLocation(), """{"providers":[${provider("nonlatin_european", "\u0416")},${provider("accented", "\u00C9", 12, 10)},${provider("ascii", "AB")}]}""")
            push("font/alt.json".toResourceLocation(), """{"providers":[${provider("ascii_sga", "A")}]}""")
            push("font/illageralt.json".toResourceLocation(), """{"providers":[${provider("asciillager", "A")}]}""")
            for (name in listOf("nonlatin_european", "accented", "ascii_sga", "asciillager")) push("textures/font/$name.png".toResourceLocation(), sheet(8, 1))
            push("textures/font/ascii.png".toResourceLocation(), sheet(8, 1, 1))
        }
        val vanillaPack = PackSources.vanilla { throw IllegalStateException("base") }
        fun pack(source: PackSource, vararg sheets: Pair<String, ByteArray>): Pack {
            val assets = MemoryAssetsManager().apply { for ((name, data) in sheets) push("textures/font/$name.png".toResourceLocation(), data) }
            return Pack("user", "user", source, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { AssetsManagerPackResources(assets, "user") }
        }
        val stack = PackStackAssetsManager(PriorityAssetsManager(IntegratedAssets.DEFAULTS, game), listOf(vanillaPack)).apply { load(null) }
        val context = context(stack)
        context.font = FontManager.create(context, SimpleLatch(0))
        fun glyph(char: Char, font: String = "default") = context.font["minecraft:$font".toResourceLocation()]!![char.code] as TextureGlyph
        /** Advance, drawn width without the transparent columns, height and ascent */
        fun state() = listOf("A" to "default", "B" to "default", "\u00C9" to "default", "\u0416" to "default", "a" to "default", "A" to "alt", "A" to "illageralt").map { (char, font) -> glyph(char[0], font).let { listOf(it.advance, it.width, it.height, it.ascent) } }
        fun space() = context.font["minecraft:default".toResourceLocation()]!![' '.code]!!.advance
        val ours = state()
        assertEquals(space(), 3.0f)

        for (source in listOf(PackSource.FOLDER, PackSource.SERVER, PackSource.WORLD)) for (cell in listOf(8, 16, 32, 64)) {
            stack.reload(listOf(vanillaPack, pack(source, "ascii" to sheet(cell, 7, 2), "accented" to sheet(cell, 4), "nonlatin_european" to sheet(cell, 6), "ascii_sga" to sheet(cell, 7), "asciillager" to sheet(cell, 3))))
            reload(context)
            val expected = listOf(listOf(8.0f, 7.0f, 8.0f, 7.0f), listOf(3.0f, 2.0f, 8.0f, 7.0f), listOf(7.0f, 6.0f, 12.0f, 10.0f), listOf(7.0f, 6.0f, 8.0f, 7.0f), ours[4], listOf(8.0f, 7.0f, 8.0f, 7.0f), listOf(4.0f, 3.0f, 8.0f, 7.0f))
            assertEquals(state(), expected, "$source with cells of $cell pixels")
            assertEquals(space(), 4.0f, "the letters of the game come with its space")

            context.font.options = setOf(FontOptions.UNIFORM)
            assertTrue(context.font["minecraft:default".toResourceLocation()]!!['A'.code] is LazyGlyph, "Force Unicode draws the unifont")
            context.font.options = setOf(FontOptions.JAPANESE_VARIANTS)
            assertEquals(state(), expected)
            context.font.options = emptySet()
        }

        // only the sheets of the pack give way, and all of ours are back without it
        stack.reload(listOf(vanillaPack, pack(PackSource.FOLDER, "accented" to sheet(16, 4), "ascii_sga" to sheet(16, 7))))
        reload(context)
        assertEquals(state(), ours.toMutableList().apply { this[2] = listOf(7.0f, 6.0f, 12.0f, 10.0f); this[5] = listOf(8.0f, 7.0f, 8.0f, 7.0f) })
        assertEquals(space(), 3.0f)
        stack.reload(listOf(vanillaPack))
        reload(context)
        assertEquals(state(), ours)
        assertEquals(space(), 3.0f)
    }

    /** A bitmap sheet of one 8 by 8 cell, the pixel at 1, 1 opaque with the red [red] */
    private fun red(red: Int): ByteArray {
        val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB).apply { setRGB(1, 1, (0xFF shl 24) or (red shl 16)) }
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    /**
     * Two F3 + S presses around a font reload, the first still writing when the second comes: each press reads the colour glyph sheets back from the font texture array,
     * and the images are written in the order of the presses, so the sheet of the reloaded font is the file left, even when the background tasks run newest first.
     */
    fun `overlapping texture dumps across a font reload leave the newer glyph sheet`() {
        val vanilla = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), bitmap("sheet", "a"))
            push("textures/font/sheet.png".toResourceLocation(), red(0x40))
        }
        val user = MemoryAssetsManager().apply { push("textures/font/sheet.png".toResourceLocation(), red(0x80)) }
        val vanillaPack = PackSources.vanilla { AssetsManagerPackResources(vanilla) }
        val userPack = Pack("user", "user", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { AssetsManagerPackResources(user, "user") }
        val stack = PackStackAssetsManager(vanilla, listOf(vanillaPack)).apply { load(null) }
        val context = context(stack)
        // no renderer is drawn: a manager without any, as the reload tells the interface renderer about the new fonts
        context::renderer.forceSet(RendererManager::class.java.allocate().apply { RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(this, linkedMapOf<Any, Any>()) })
        context.font = FontManager.create(context, SimpleLatch(0))
        val folder = Files.createTempDirectory("texture-dump").toFile()
        val pending = ArrayDeque<Runnable>()
        val background = Executor { pending += it }
        fun press() = TextureDump.dump(null, TextureDump.glyphSheets(context.font.sheets(), context.textures.font), folder, true, background)
        try {
            val first = press()
            stack.reload(listOf(stack.packs.first(), userPack))
            context.reloadFonts(null)
            val second = press()
            while (pending.isNotEmpty()) pending.removeLast().run()
            assertTrue(first.isDone)
            second.join()
            val image = ImageIO.read(File(folder, "minecraft_default_0_0.png"))
            assertEquals(image.getRGB(1, 1) shr 16 and 0xFF, 0x80)
            assertEquals(image.getRGB(0, 0), 0xFF000000.toInt(), "transparent texels are opaque black")
        } finally {
            folder.deleteRecursively()
        }
    }

    fun `a missing or failed default font fails the build`() {
        val failed = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), bitmap("missing", "a"))
        }
        val failedStack = PackStackAssetsManager(failed, listOf(PackSources.vanilla { throw IllegalStateException("base") })).apply { load(null) }
        val missingStack = PackStackAssetsManager(MemoryAssetsManager(), listOf(PackSources.vanilla { throw IllegalStateException("base") })).apply { load(null) }
        for (stack in listOf(failedStack, missingStack)) {
            val context = context(stack)
            assertThrows(IllegalStateException::class.java) { FontManager().build(context, context.environment.assets) }
        }

        val malformed = MemoryAssetsManager().apply { push("font/default.json".toResourceLocation(), "{") }
        val malformedStack = PackStackAssetsManager(malformed, listOf(PackSources.vanilla { throw IllegalStateException("base") })).apply { load(null) }
        val context = context(malformedStack)
        val build = FontManager().build(context, context.environment.assets)
        assertTrue(FontLoader.DEFAULT in build.fonts)
    }

    /** TrueType metrics are read by the build, bitmaps are rendered when first drawn and again after a font option changed */
    fun `true type glyphs are rendered when first drawn`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val array = context.textures.font as DummyFontTextureArray
        val glyph = context.font.default['A'.code]!!
        assertTrue(glyph.advance > 0.0f)
        assertEquals(array.written, emptyList<Int>())

        context.draw(glyph)
        context.draw(glyph)
        assertEquals(array.added.size, 1)
        assertEquals(array.written, array.added)

        // the dropped glyphs' page is used again
        context.font.options = setOf(FontOptions.UNIFORM)
        context.draw(glyph)
        assertEquals(array.added.size, 1)
        assertEquals(array.written, List(2) { array.added[0] })
    }

    /** The TrueType providers of a build render into one atlas, so they fill one glyph page together and drop their glyphs together */
    fun `true type providers share the atlas of their build`() {
        val context = context(trueTypeAssets("""{"providers":[{"type":"ttf","file":"minecraft:boxes.ttf","skip":"A"},{"type":"ttf","file":"minecraft:boxes.ttf","size":9.0}]}"""))
        context.font = FontManager.create(context, SimpleLatch(0))
        val array = context.textures.font as DummyFontTextureArray
        val providers = (context.font.default as Font).providers.map { it.type }.filterIsInstance<TrueTypeFontType>()
        assertEquals(providers.size, 2)
        val first = context.font.default['B'.code]!!
        val second = context.font.default['A'.code]!!
        assertSame(first, providers[0]['B'.code])
        assertSame(second, providers[1]['A'.code])

        context.draw(first)
        context.draw(second)
        assertEquals(array.added.size, 1)
        assertEquals(array.written, List(2) { array.added[0] })

        context.font.options = setOf(FontOptions.UNIFORM)
        context.draw(first)
        context.draw(second)
        assertEquals(array.added.size, 1)
        assertEquals(array.written, List(4) { array.added[0] })
    }

    /** The boxes font with its first outline glyph made invalid, so FreeType opens the face but can not load that glyph */
    private fun brokenFont(): ByteArray {
        val data = javaClass.getResourceAsStream("/font/boxes.ttf")!!.use { it.readAllBytes() }
        val buffer = ByteBuffer.wrap(data)
        val table = (0 until buffer.getShort(4).toInt()).first {
            String(data, 12 + it * 16, 4, Charsets.US_ASCII) == "glyf"
        }
        val offset = buffer.getInt(12 + table * 16 + 8)
        buffer.putShort(offset, Short.MAX_VALUE)
        return data
    }

    @Test
    fun `a freetype glyph error fails the build`() {
        val assets = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{" ":4}}]}""")
            push("test:font/bad.json".toResourceLocation(), """{"providers":[{"type":"ttf","file":"minecraft:boxes.ttf"}]}""")
            push("font/boxes.ttf".toResourceLocation(), brokenFont())
        }
        val stack = PackStackAssetsManager(assets, listOf(PackSources.vanilla { AssetsManagerPackResources(assets) })).apply { load(null) }
        val context = context(stack)
        assertThrows(IllegalStateException::class.java) { FontManager().build(context, context.environment.assets) }
    }

    @Test
    fun `a broken shadowed ttf glyph does not reject the default font`() {
        val assets = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{"A":5}},{"type":"ttf","file":"minecraft:boxes.ttf"}]}""")
            push("font/boxes.ttf".toResourceLocation(), brokenFont())
        }
        val stack = PackStackAssetsManager(assets, listOf(PackSources.vanilla { AssetsManagerPackResources(assets) })).apply { load(null) }
        val context = context(stack)
        val build = FontManager().build(context, context.environment.assets)
        try {
            val font = build.fonts[FontLoader.DEFAULT]!!
            assertEquals(font['A'.code]!!.advance, 5.0f)
            assertTrue(font['B'.code]!!.advance > 0.0f)
        } finally {
            build.close()
        }
    }

    @Test
    fun `a broken ttf glyph of an inactive provider fails the build when no other provider has it before`() {
        val assets = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{" ":4}}]}""")
            push("test:font/filtered.json".toResourceLocation(), """{"providers":[{"type":"ttf","file":"minecraft:boxes.ttf","filter":{"uniform":true}}]}""")
            push("font/boxes.ttf".toResourceLocation(), brokenFont())
        }
        val stack = PackStackAssetsManager(assets, listOf(PackSources.vanilla { AssetsManagerPackResources(assets) })).apply { load(null) }
        val context = context(stack)
        assertThrows(IllegalStateException::class.java) { FontManager().build(context, context.environment.assets) }
    }

    @Test
    fun `toggling a font option onto a broken glyph makes the whole font missing until the next toggle`() {
        for ((option, filter) in listOf(FontOptions.UNIFORM to "uniform", FontOptions.JAPANESE_VARIANTS to "jp")) {
            val others = (0 until 4).map { "test:other_$it".toResourceLocation() }
            val assets = MemoryAssetsManager().apply {
                push("font/default.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{" ":4}}]}""")
                push("test:font/broken.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{" ":4}},{"type":"bitmap","file":"minecraft:font/sheet.png","ascent":7,"chars":["Ab"],"filter":{"$filter":false}},{"type":"ttf","file":"minecraft:boxes.ttf"}]}""")
                for (other in others) push("test:font/${other.path}.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{"a":5},"filter":{"$filter":true}},{"type":"space","advances":{"a":3}}]}""")
                push("textures/font/sheet.png".toResourceLocation(), png(4, 2))
                push("font/boxes.ttf".toResourceLocation(), brokenFont())
            }
            val stack = PackStackAssetsManager(assets, listOf(PackSources.vanilla { AssetsManagerPackResources(assets) })).apply { load(null) }
            val context = context(stack)
            val manager = FontManager()
            manager.use(context, manager.build(context, context.environment.assets))
            try {
                val broken = manager["test:broken".toResourceLocation()] as Font
                assertEquals(broken['A'.code].advance, 5.0f)

                manager.options = setOf(option)
                assertTrue(manager.interrupted)
                assertEquals(manager.options, setOf(option))
                assertTrue(broken.active.isEmpty())
                for (char in "AbB z") assertSame(manager.glyph(broken, char.code), manager.missingGlyph, "$char")
                assertEquals(manager.missingGlyph.advance, 6.0f)
                for (other in others) assertTrue(manager[other]!!['a'.code]!!.advance in listOf(3.0f, 5.0f))

                manager.options = emptySet()
                assertFalse(manager.interrupted)
                assertEquals(broken['A'.code].advance, 5.0f)
                assertEquals(broken[' '.code].advance, 4.0f)
                for (other in others) assertEquals(manager[other]!!['a'.code]!!.advance, 3.0f)
            } finally {
                manager.close()
            }
        }
    }

    @Test
    fun `a ttf glyph that fails to draw keeps its size and draws nothing`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val font = context.font.default.trueType()
        val glyph = font['A'.code]!!
        val advance = glyph.advance
        glyph.javaClass.getDeclaredField("index").apply { isAccessible = true }.set(glyph, 0xFFFF)
        context.draw(glyph)
        val texture = (glyph as RasterizedCodePointRenderer).texture
        assertNotSame(texture, (context.font.missingGlyph as RasterizedCodePointRenderer).texture)
        assertEquals(glyph.advance, advance)
        val atlas = TrueTypeFontType::class.java.getDeclaredField("atlas").apply { isAccessible = true }.get(font)
        val page = (atlas.javaClass.getDeclaredField("pages").apply { isAccessible = true }.get(atlas) as List<*>).single()!!
        val buffer = page.javaClass.getDeclaredField("buffer").apply { isAccessible = true }.get(page) as TextureBuffer
        for (x in 0 until 32) for (y in 0 until 32) assertEquals(buffer[x, y].alpha, 0)
        val healthy = trueTypeContext().also { it.font = FontManager.create(it, SimpleLatch(0)) }.font.default['A'.code] as RasterizedCodePointRenderer
        assertEquals(size(glyph), size(healthy))
    }

    private fun size(glyph: RasterizedCodePointRenderer) = (glyph as GlyphRenderer).let { listOf(it.pixelWidth.toFloat(), it.pixelHeight.toFloat(), it.bearingLeft, it.bearingTop, it.advance) }

    @Test
    fun `after an interrupted option change a join keeps the fonts and a reload builds them again`() {
        val space = """{"providers":[{"type":"space","advances":{" ":4}}]}"""
        val fixed = MemoryAssetsManager().apply { push("font/default.json".toResourceLocation(), space) }
        val assets = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), space)
            push("test:font/broken.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{"A":7},"filter":{"uniform":false}},{"type":"ttf","file":"minecraft:boxes.ttf"}]}""")
            push("font/boxes.ttf".toResourceLocation(), brokenFont())
        }
        val context = context(PackStackAssetsManager(assets, listOf(PackSources.vanilla { AssetsManagerPackResources(assets) })).apply { load(null) })
        context.font = FontManager.create(context, SimpleLatch(0))
        try {
            RenderContext::class.java.getDeclaredField("fontKey").apply { isAccessible = true }.set(context, "key")
            context.font.options = setOf(FontOptions.UNIFORM)
            assertTrue(context.font.interrupted)

            val build = context.font["test:broken".toResourceLocation()]
            context.reloadFonts("key")
            assertSame(context.font["test:broken".toResourceLocation()], build)

            assertThrows(IllegalStateException::class.java) { context.reloadFonts(null) }
            assertSame(context.font["test:broken".toResourceLocation()], build)

            val repaired = context(PackStackAssetsManager(fixed, listOf(PackSources.vanilla { AssetsManagerPackResources(fixed) })).apply { load(null) })
            context.font.use(context, context.font.build(context, repaired.environment.assets))
            assertFalse(context.font.interrupted)
        } finally {
            context.font.close()
        }
    }

    @Test
    fun `filtered lookup skips a broken glyph and uses the missing glyph when no fallback is active`() {
        val assets = MemoryAssetsManager().apply {
            val definition = """
                {"providers":[
                    {"type":"space","advances":{"A":40}},
                    {"type":"ttf","file":"minecraft:boxes.ttf"},
                    {"type":"space","advances":{"A":7,"z":3},"filter":{"uniform":true}}
                ]}
            """.trimIndent()
            push("font/default.json".toResourceLocation(), definition)
            push("font/boxes.ttf".toResourceLocation(), brokenFont())
        }
        val stack = PackStackAssetsManager(assets, listOf(PackSources.vanilla { AssetsManagerPackResources(assets) })).apply { load(null) }
        val context = context(stack)
        val build = FontManager().build(context, context.environment.assets)
        try {
            val font = build.fonts[FontLoader.DEFAULT] as Font
            assertEquals(font['A'.code]!!.advance, 40.0f)
            assertSame(font.getFiltered('A'.code), build.missingGlyph)
            assertTrue(font['B'.code]!!.advance > 0.0f)

            font.update(setOf(FontOptions.UNIFORM))

            assertEquals(font['A'.code]!!.advance, 40.0f)
            assertEquals(font['z'.code]!!.advance, 3.0f)
            assertEquals(font.getFiltered('A'.code).advance, 7.0f)
        } finally {
            build.close()
        }
    }

    private fun trueTypeAssets(definition: String = """{"providers":[{"type":"ttf","file":"minecraft:boxes.ttf"}]}"""): PackStackAssetsManager {
        val assets = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), definition)
            push("font/boxes.ttf".toResourceLocation(), javaClass.getResourceAsStream("/font/boxes.ttf")!!.readAllBytes())
        }
        return PackStackAssetsManager(assets, listOf(PackSources.vanilla { AssetsManagerPackResources(assets) })).apply { load(null) }
    }

    private fun trueTypeContext() = context(trueTypeAssets())

    private fun FontType?.trueType() = (this as Font).providers.map { it.type }.filterIsInstance<TrueTypeFontType>().single()

    /** Draws [glyph] on the render thread of this context and uploads the glyph pages it changed, as a frame does before drawing */
    private fun RenderContext.draw(glyph: CodePointRenderer) = Rendering.runInContext(this) {
        glyph.render(Vec2f(), TextRenderProperties.DEFAULT, ChatColors.WHITE, null, false, false, 1.0f, DummyComponentConsumer(), null)
        textures.font.flush()
    }

    /** Whether the Freetype face of [font] is freed: its glyph [codePoint], drawn for the first time, renders nothing into the glyph pages */
    private fun RenderContext.freed(font: TrueTypeFontType, codePoint: Int = 'A'.code): Boolean {
        val array = textures.font as DummyFontTextureArray
        val written = array.written.size
        draw(font[codePoint]!!)
        return array.written.size == written
    }

    /** The Freetype faces of replaced fonts are freed by the reload, not left to the garbage collector */
    fun `a reload frees the replaced true type faces`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val first = context.font.default.trueType()
        val missing = context.font.missingGlyph
        val glyph = context.font.default['B'.code]!!
        reload(context)
        val second = context.font.default.trueType()
        assertNotSame(first, second)
        // a glyph of the freed font that is drawn after the reload draws as the missing glyph
        context.draw(glyph)
        assertSame((glyph as RasterizedCodePointRenderer).texture, (missing as RasterizedCodePointRenderer).texture)
        assertTrue(context.freed(first))
        assertFalse(context.freed(second))
    }

    /** A build that is not used, as when the current fonts were already built from the same files, frees its faces */
    fun `an unused build frees its true type faces`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        RenderContext::class.java.getDeclaredField("fontKey").apply { isAccessible = true }.set(context, "key")
        val build = context.font.build(context, context.environment.assets)
        val font = build.fonts[FontLoader.DEFAULT].trueType()
        context.reloadFonts("key", build)
        assertTrue(context.freed(font))
        assertFalse(context.freed(context.font.default.trueType()))
    }

    /** A reload whose upload fails frees the faces of the build it was given; the current fonts stay and keep drawing */
    fun `a failed reload frees the faces of its build`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val current = context.font.default.trueType()
        val assets = context.environment.assets
        val build = context.font.build(context, assets)
        val font = build.fonts[FontLoader.DEFAULT].trueType()
        val prepared = RenderContext.PreparedFonts(assets, "next", build)
        val textures = context.textures as DummyTextureManager
        val array = textures.font
        textures::font.forceSet(FailingFontTextureArray(context))
        try {
            assertThrows(IllegalStateException::class.java) { context.reloadFonts(prepared) }
        } finally {
            textures::font.forceSet(array)
        }
        prepared.close()
        assertTrue(context.freed(font))
        assertSame(context.font.default.trueType(), current)
        assertFalse(context.freed(current))
    }

    /** A build that fails while its fonts are made current, after it was uploaded, is closed; the current build stays current and open */
    fun `a build failing while it is made current is closed`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val current = context.font.default.trueType()
        val revision = context.fontRevision
        val build = context.font.build(context, context.environment.assets)
        val font = build.fonts[FontLoader.DEFAULT].trueType()
        val failing = FailingFontType()
        build::fonts.forceSet(build.fonts + ("test:failing".toResourceLocation() to Font(listOf(FontProvider(failing)), build.missingGlyph)))
        failing.armed = true
        assertThrows(IllegalStateException::class.java) { context.font.use(context, build) }
        assertEquals(context.fontRevision, revision)
        assertTrue(context.freed(font))
        assertSame(context.font.default.trueType(), current)
        assertFalse(context.freed(current))

        // the build that is kept is not closed when it is made current again
        failing.armed = false
        val next = context.font.build(context, context.environment.assets)
        context.font.use(context, next)
        context.font.use(context, next)
        assertFalse(context.freed(context.font.default.trueType()))
        assertTrue(context.freed(current))
    }

    /** A font whose code points can not be read once it is armed */
    private class FailingFontType : FontType {
        var armed = false
        override val codePoints: IntSet get() = if (armed) throw IllegalStateException("The font failed") else IntSets.EMPTY_SET
        override fun get(codePoint: Int): CodePointRenderer? = null
    }

    /** Prepared fonts dropped before their reload, as when it is cancelled, its owner is gone or the render loop stopped, free their faces; a taken build is left to the reload */
    fun `dropped prepared fonts free their faces`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val assets = context.environment.assets
        val dropped = context.font.build(context, assets)
        RenderContext.PreparedFonts(assets, "key", dropped).close()
        assertTrue(context.freed(dropped.fonts[FontLoader.DEFAULT].trueType()))

        val taken = context.font.build(context, assets)
        val prepared = RenderContext.PreparedFonts(assets, "key", taken)
        assertSame(prepared.take(), taken)
        prepared.close()
        assertFalse(context.freed(taken.fonts[FontLoader.DEFAULT].trueType()))
        taken.close()
    }

    /** Closing the font manager at shutdown frees the faces of the current fonts */
    fun `closing the fonts frees the true type faces`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val font = context.font.default.trueType()
        context.font.close()
        assertTrue(context.freed(font))
        context.font.close()
    }

    /** A glyph rasterized while its build is closed by a reload lands before the atlas is cleared, so nothing of it is uploaded and it draws as the missing glyph afterwards */
    fun `closing a build waits for the glyph being rasterized`() {
        val context = trueTypeContext()
        context.font = FontManager.create(context, SimpleLatch(0))
        val array = context.textures.font as DummyFontTextureArray
        val build = context.font.build(context, context.environment.assets)
        val font = build.fonts[FontLoader.DEFAULT].trueType()
        val glyph = font['A'.code]!!
        val written = array.written.size
        // holding the face is what a rasterization in progress on another thread does
        val face = TrueTypeFontType::class.java.getDeclaredField("face").apply { isAccessible = true }.get(font)
        val closing = Thread { build.close() }
        synchronized(face) {
            closing.start()
            val deadline = System.nanoTime() + 60_000_000_000L
            while (closing.state != Thread.State.BLOCKED) {
                assertTrue(closing.isAlive && System.nanoTime() < deadline, "the close did not wait for the face")
                Thread.onSpinWait()
            }
            Rendering.runInContext(context) { glyph.render(Vec2f(), TextRenderProperties.DEFAULT, ChatColors.WHITE, null, false, false, 1.0f, DummyComponentConsumer(), null) }
        }
        closing.join(60_000)
        assertFalse(closing.isAlive)
        Rendering.runInContext(context) { array.flush() }
        assertEquals(array.written.size, written, "a glyph added during the close was uploaded")
        context.draw(glyph)
        assertEquals(array.written.size, written)
        assertSame((glyph as RasterizedCodePointRenderer).texture, (build.missingGlyph as RasterizedCodePointRenderer).texture)
    }

    /** A font texture array whose uploads fail */
    private class FailingFontTextureArray(context: RenderContext) : FontTextureArray(context, GlyphAtlas.PAGE_SIZE, FontCompressions.NONE) {
        override val index = context.system.textureUnits.allocate()

        override fun upload(pages: List<Texture>) = throw IllegalStateException("The upload failed")
        override fun load(latch: AbstractLatch?) = Unit
        override fun use(shader: TextureShader, name: String) = Unit
        override fun place(page: Texture, array: Int, layer: Int, uvEnd: Vec2f?) = Unit
        override fun assign(page: Texture, layer: Int, uvEnd: Vec2f?) = Unit
        override fun add(layer: Int) = Unit
        override fun write(layer: Int, x: Int, y: Int, glyph: TextureBuffer) = Unit
    }

    fun `every reload starts a new font revision`() {
        val (context, _, _) = create()
        val revision = context.fontRevision
        reload(context)
        assertEquals(context.fontRevision, revision + 1)
        reload(context)
        assertEquals(context.fontRevision, revision + 2)
    }

    fun `fonts built off the render thread upload without reading the assets again`() {
        val (context, stack, user) = create()
        stack.reload(listOf(stack.packs.first(), user))
        var build: FontBuild? = null
        Thread { build = context.font.build(context, context.environment.assets) }.apply { start(); join() }
        assertTrue(build!!.pages.all { it.state == TextureStates.LOADED }, "the glyph pages were not decoded by the build")
        val revision = context.fontRevision

        stack.reload(listOf(stack.packs.first()))
        context.font.use(context, build!!)

        val glyph = context.font.default['a'.code] as TextureGlyph
        assertEquals(glyph.advance, 8.0f)
        assertNotNull(glyph.texture.renderData, "the built glyph page was not uploaded")
        assertEquals(context.fontRevision, revision + 1)
    }

    /** Underlines are drawn with the white glyph of the glyph pages, so their faded fragments are discarded like the glyphs */
    fun `underlines use the white glyph of the glyph pages`() {
        val (context, _, _) = create()
        val textures = ArrayList<ShaderTexture>()
        var quads = 0
        val consumer = object : CharVertexConsumer {
            override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
                quads++
            }

            override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
                textures += texture
            }
        }
        val text = TextComponent("a").underline()
        val properties = TextRenderProperties(shadow = false)
        val info = TextRenderInfo(Vec2f.MAX)
        ChatComponentRenderer.render(TextOffset(), context.font, properties, info, null, null, text)
        info.rewind()
        ChatComponentRenderer.render(TextOffset(), context.font, properties, info, consumer, null, text)

        assertEquals(quads, 0)
        assertEquals(textures.size, 2)
        val white = textures[1] as Texture
        assertNotNull(white.renderData, "the white glyph is not on the glyph pages")
        val buffer = white.data.buffer
        assertEquals(buffer.size, Vec2i(5, 8))
        for (x in 0 until 5) for (y in 0 until 8) assertEquals(buffer[x, y].argb, -1)
    }

    /** Text background fills (world text, name tags) are drawn with the white glyph of the glyph pages too, before the glyphs */
    fun `background fills use the white glyph of the glyph pages`() {
        val (context, _, _) = create()
        val white = context.font.whiteGlyph!!
        val textures = ArrayList<ShaderTexture>()
        val tints = ArrayList<RGBAColor>()
        var quads = 0
        val consumer = object : CharVertexConsumer {
            override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
                quads++
            }

            override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
                textures += texture
                tints += tint
            }
        }

        ChatComponentRenderer.render3d(context.font, TextRenderProperties(shadow = false), Vec2f.MAX, consumer, TextComponent("a"))
        assertEquals(quads, 0)
        assertEquals(textures.size, 2)
        assertSame(textures[0], white.texture)
        assertEquals(tints[0], RenderConstants.TEXT_BACKGROUND_COLOR)
        assertNotSame(textures[1], white.texture)

        textures.clear(); tints.clear()
        BillboardTextFeature.render(context.font, TextComponent("a"), 0xFF, 0x40000000, consumer)
        assertEquals(quads, 0)
        assertEquals(textures.size, 2)
        assertSame(textures[0], white.texture)
        assertEquals(tints[0], RGBAColor(0, 0, 0, 0x40))
        assertNotSame(textures[1], white.texture)
    }
}
