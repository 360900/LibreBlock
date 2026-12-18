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

package org.libreblock.gui.rendering.font

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.loader.FontLoader
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.TestGlyphAtlas
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontOptions
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.font.types.truetype.TrueTypeFontType
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType.HexGlyph
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType.SizeOverride
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.KUtil.toResourceLocation
import java.io.IOException

/** Test vectors of spec rendering/text, Font files and provider order and Provider types. */
class FontSpecTest {
    private val missing = MissingGlyph.create(null)

    private fun bitmap(buffer: RGBA8Buffer, height: Int, ascent: Int, vararg rows: IntArray) = BitmapFontType.load(buffer, Texture(MemoryLoader { buffer }), BitmapFontType.Definition("font/test.png".toResourceLocation(), height, ascent, rows.toList()), missing)

    private fun unihex(line: String, overrides: List<SizeOverride> = emptyList()): Pair<FontType, Int> {
        val glyphs = Int2ObjectOpenHashMap<HexGlyph>()
        UnihexFontType.read(line.toByteArray(), glyphs)
        return UnihexFontType.load(glyphs, overrides, GlyphAtlas(null), missing) to glyphs.keys.first()
    }

    @Test
    fun `bitmap advance from the rightmost opaque column`() {
        val buffer = RGBA8Buffer(Vec2i(16, 8))
        buffer.setRGBA(4, 2, 0xFF, 0x10, 0x20, 0xFF)
        val font = bitmap(buffer, 8, 7, intArrayOf('A'.code, 'B'.code))

        val a = font['A'.code]!!
        assertEquals(6.0f, a.advance)
        assertEquals(8.0f, a.quadWidth)
        assertEquals(8.0f, a.quadHeight)
        assertEquals(0.0f, a.topOffset)
        assertEquals(0.0f, a.leftBearing)
        assertEquals(1.0f, font['B'.code]!!.advance)
    }

    @Test
    fun `bitmap 16x16 cell scaled to height 8`() {
        assertEquals(listOf(6, 6, 7), listOf(9, 10, 11).map { BitmapFontType.advance(it, 8.0f / 16.0f) })
    }

    private class Shear : CharVertexConsumer {
        var shifts = 0.0f to 0.0f
        var top = 0.0f to 0.0f
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            top = start.y to end.y
            shifts = topShift to bottomShift
        }
    }

    @Test
    fun `bitmap ascent 10 height 12 quad and italic shear`() {
        val buffer = RGBA8Buffer(Vec2i(8, 12))
        buffer.setRGBA(3, 5, 0xFF, 0xFF, 0xFF, 0xFF)
        val glyph = bitmap(buffer, 12, 10, intArrayOf('ä'.code))['ä'.code]!!
        assertEquals(-3.0f, glyph.topOffset)
        assertEquals(9.0f, glyph.topOffset + glyph.quadHeight)

        val consumer = Shear()
        glyph.render(Vec2f(0.0f, 0.0f), TextRenderProperties(charSpacing = CharSpacing.VERTICAL), ChatColors.WHITE, null, false, true, 1.0f, consumer, null)
        assertEquals(-3.0f to 9.0f, consumer.top)
        assertEquals(1.75f to -1.25f, consumer.shifts)
    }

    @Test
    fun `bitmap duplicate code point keeps the last entry and skips U+0000`() {
        val buffer = RGBA8Buffer(Vec2i(24, 8))
        buffer.setRGBA(1, 0, 0xFF, 0xFF, 0xFF, 0xFF)
        buffer.setRGBA(8 + 5, 0, 0xFF, 0xFF, 0xFF, 0xFF)
        val font = bitmap(buffer, 8, 7, intArrayOf('a'.code, 'a'.code, 0))
        assertEquals(7.0f, font['a'.code]!!.advance)
        assertNull(font[0])
    }

    @Test
    fun `bitmap ascent above height is invalid`() {
        assertThrows(FontCodecException::class.java) { BitmapFontType.parse(mapOf("file" to "minecraft:font/ascii.png", "height" to 8, "ascent" to 9, "chars" to listOf("a"))) }
    }

    @Test
    fun `glyph wider than 256 pixels is the missing glyph`() {
        val buffer = RGBA8Buffer(Vec2i(300, 10))
        buffer.setRGBA(10, 5, 0xFF, 0xFF, 0xFF, 0xFF)
        val glyph = bitmap(buffer, 8, 7, intArrayOf('X'.code))['X'.code]!!
        assertSame(missing, glyph)
        assertEquals(6.0f, glyph.advance)
    }

    @Test
    fun `unihex 8 bit A`() {
        val (font, codePoint) = unihex("0041:0000000018242442427E424242420000")
        val glyph = font[codePoint]!!
        assertEquals(4.0f, glyph.advance)
        assertEquals(3.0f, glyph.quadWidth)
        assertEquals(8.0f, glyph.quadHeight)
        assertEquals(0.0f, glyph.topOffset)
        assertEquals(0.5f, glyph.boldOffset)
        assertEquals(0.5f, glyph.shadowOffset)
    }

    @Test
    fun `unihex 8 bit blank glyph`() {
        val (font, codePoint) = unihex("0020:" + "0".repeat(32))
        assertEquals(5.0f, font[codePoint]!!.advance)
    }

    @Test
    fun `unihex 16 bit rows OR to 0x7FFE`() {
        val glyphs = Int2ObjectOpenHashMap<HexGlyph>()
        UnihexFontType.read(("4E00:7FFE" + "0000".repeat(15)).toByteArray(), glyphs)
        assertEquals(listOf(1, 14), UnihexFontType.bounds(0x4E00, glyphs[0x4E00], emptyList()).toList())
        val glyph = UnihexFontType.load(glyphs, emptyList(), GlyphAtlas(null), missing)[0x4E00]!!
        assertEquals(8.0f, glyph.advance)
        assertEquals(7.0f, glyph.quadWidth)
    }

    @Test
    fun `unihex size override`() {
        val (font, codePoint) = unihex("3042:" + "0".repeat(32), listOf(SizeOverride(0x3000, 0x30FF, 0, 15)))
        assertEquals(9.0f, font[codePoint]!!.advance)
        assertEquals(8.0f, font[codePoint]!!.quadWidth)
        assertThrows(FontCodecException::class.java) { UnihexFontType.parseOverrides(mapOf("size_overrides" to listOf(mapOf("from" to "A", "to" to "A", "left" to 0, "right" to 7)))) }
    }

    @Test
    fun `unihex lowercase digits or carriage return fail`() {
        assertThrows(IOException::class.java) { UnihexFontType.read("004a:0000000018242442427E424242420000".toByteArray(), Int2ObjectOpenHashMap()) }
        assertThrows(IOException::class.java) { UnihexFontType.read("0041:0000000018242442427E424242420000\r\n".toByteArray(), Int2ObjectOpenHashMap()) }
    }

    @Test
    fun `ttf pixel size, transform delta and metrics`() {
        assertEquals(22, TrueTypeFontType.pixelsPerEm(11.0f, 2.0f))
        assertEquals(listOf(128, 256), TrueTypeFontType.shift(1.0f, -2.0f, 2.0f).toList())
        val advance = TrueTypeFontType.advance(704, 2.0f)
        assertEquals(5.5f, advance)
        val glyph = TestGlyphAtlas.with { TrueTypeFontType.glyph(advance, 1, 15, 10, 16, 2.0f, it, missing) { _, _ -> 0xFF } }
        assertEquals(0.5f, glyph.leftBearing)
        assertEquals(5.0f, glyph.quadWidth)
        assertEquals(-0.5f, glyph.topOffset)
        assertEquals(8.0f, glyph.quadHeight)
    }

    @Test
    fun `grayscale coverage goes into all four channels`() {
        val buffer = A8Buffer(Vec2i(2, 2))
        buffer.setA(1, 1, 128)
        val rgba = FontTextureArray.rgba(buffer)
        assertEquals(listOf(128, 128, 128, 128), rgba.getRGBA(1, 1).let { listOf(it.red, it.green, it.blue, it.alpha) })
    }

    @Test
    fun `glyph pages pack glyphs one pixel apart with an inset of 0_01 texels`() {
        val atlas = GlyphAtlas(null)
        val first = atlas.add(10, 10, 6.0f, 1.0f, 0.0f, 7.0f, 1.0f, 1.0f) { _, _ -> 0xFF }
        val second = atlas.add(10, 10, 6.0f, 1.0f, 0.0f, 7.0f, 1.0f, 1.0f) { _, _ -> 0xFF }
        assertEquals(Vec2i(256, 256), (atlas.pages.single().loader as MemoryLoader).loader().size)
        assertEquals(0.01f / 256.0f, first.uvStart.x, 1.0e-7f)
        assertEquals((10.0f - 0.01f) / 256.0f, first.uvEnd.x, 1.0e-7f)
        assertEquals((11.0f + 0.01f) / 256.0f, second.uvStart.x, 1.0e-7f)
        val tall = atlas.add(256, 256, 6.0f, 1.0f, 0.0f, 7.0f, 1.0f, 1.0f) { _, _ -> 0xFF }
        assertEquals(2, atlas.pages.size)
        assertEquals(0.01f / 256.0f, tall.uvStart.x, 1.0e-7f)
        assertEquals((256.0f - 0.01f) / 256.0f, tall.uvEnd.y, 1.0e-7f)
    }

    @Test
    fun `missing glyph is a 5x8 border with advance 6`() {
        val buffer = MissingGlyph.buffer()
        assertEquals(0xFF, buffer.getA(0, 0))
        assertEquals(0xFF, buffer.getA(4, 7))
        assertEquals(0x00, buffer.getA(2, 3))
        assertEquals(6.0f, missing.advance)
        assertEquals(5.0f, missing.quadWidth)
        assertEquals(8.0f, missing.quadHeight)
    }

    private fun resolve(vararg packs: MemoryPack): Map<ResourceLocation, List<FontProvider>> {
        val assets = PriorityAssetsManager().apply { packs.forEach { this += it } }
        return FontLoader.resolve(FontLoader.definitions(assets), null) { EmptyFontType(EmptyFontType.load(it.data)) }
    }

    @Test
    fun `packs concatenate, the highest first`() {
        val pack = MemoryPack(mapOf("minecraft:font/default.json" to """{"providers":[{"type":"space","advances":{"a":7}}]}"""))
        val vanilla = MemoryPack(mapOf("minecraft:font/default.json" to """{"providers":[{"type":"space","advances":{" ":4,"a":5}}]}"""))
        val font = Font(resolve(pack, vanilla)[minecraft("default")]!!, missing)
        assertEquals(11.0f, font['a'.code].advance + font[' '.code].advance)
    }

    @Test
    fun `referencing filter overrides the referenced one`() {
        val merged = FontProvider(EmptyFontType.of(), mapOf(FontOptions.UNIFORM to false)).reference(mapOf(FontOptions.UNIFORM to true))
        assertEquals(mapOf(FontOptions.UNIFORM to true), merged.filter)
        assertFalse(merged.isActive(emptySet()))
    }

    @Test
    fun `force unicode font disables uniform false providers`() {
        val font = Font(listOf(FontProvider(EmptyFontType.of(' '.code to 4.0f)), FontProvider(EmptyFontType.of('a'.code to 5.0f), mapOf(FontOptions.UNIFORM to false))), missing)
        assertEquals(5.0f, font['a'.code].advance)
        font.update(setOf(FontOptions.UNIFORM))
        assertSame(missing, font['a'.code])
    }

    @Test
    fun `chat input skips suspicious glyphs of providers that are first somewhere`() {
        val wide = EmptyFontType.of('q'.code to 40.0f)
        val font = Font(listOf(FontProvider(wide), FontProvider(EmptyFontType.of('q'.code to 6.0f, 'r'.code to 5.0f))), missing)
        assertEquals(40.0f, font['q'.code].advance)
        assertEquals(6.0f, font.getFiltered('q'.code).advance)

        val shadowed = Font(listOf(FontProvider(wide), FontProvider(EmptyFontType.of('q'.code to 6.0f))), missing)
        assertSame(missing, shadowed.getFiltered('q'.code))
    }

    @Test
    fun `reference cycles and missing references fail the font`() {
        val fonts = resolve(MemoryPack(mapOf(
            "minecraft:font/a.json" to """{"providers":[{"type":"reference","id":"minecraft:b"}]}""",
            "minecraft:font/b.json" to """{"providers":[{"type":"reference","id":"minecraft:a"}]}""",
            "minecraft:font/c.json" to """{"providers":[{"type":"reference","id":"minecraft:none"}]}""",
        )))
        assertFalse(minecraft("a") in fonts)
        assertFalse(minecraft("c") in fonts)
    }

    @Test
    fun `unknown font draws the missing glyph, the space included`() {
        val fonts = FontManager(Font(listOf(FontProvider(EmptyFontType.of(' '.code to 4.0f, 'a'.code to 5.0f))), missing))
        val unknown = fonts.resolve(ResourceLocation("test", "none"))
        assertSame(fonts.missingGlyph, fonts.glyph(unknown, 'a'.code))
        assertSame(fonts.missingGlyph, fonts.glyph(unknown, ' '.code))
        assertEquals(6.0f, fonts.glyph(unknown, ' '.code).advance)
    }

    @Test
    fun `malformed font files are skipped for their pack only`() {
        val broken = MemoryPack(mapOf("minecraft:font/default.json" to "{not valid json"))
        val vanilla = MemoryPack(mapOf("minecraft:font/default.json" to """{"providers":[{"type":"space","advances":{" ":4}}]}"""))
        assertEquals(1, resolve(broken, vanilla)[minecraft("default")]!!.size)
    }
}
