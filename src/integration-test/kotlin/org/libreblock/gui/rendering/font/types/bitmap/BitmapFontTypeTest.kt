/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.font.types.bitmap

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontBuild
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyFontTextureArray
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.Transparency
import java.awt.color.ColorSpace
import java.awt.image.BufferedImage
import java.awt.image.ComponentColorModel
import java.awt.image.DataBuffer
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

@Test(groups = ["font"])
class BitmapFontTypeTest {
    private val missing = MissingGlyph.create(null)

    /** A sheet with cells of [width] x [height]; [end] is the last opaque column of each cell */
    private fun load(end: IntArray, width: Int = 8, height: Int = 8, ascent: Int = 7, chars: Array<IntArray>): BitmapFontType {
        val columns = chars[0].size
        val buffer = RGBA8Buffer(Vec2i(width * columns, chars.size * height))
        for (row in chars.indices) {
            for (char in 0 until columns) {
                val last = end.getOrNull(row * columns + char) ?: -1
                for (x in 0..last) buffer.setRGBA(char * width + x, row * height + height / 2, 0xFF, 0xFF, 0xFF, 0xFF)
            }
        }
        val definition = BitmapFontType.Definition("font/test.png".toResourceLocation(), height, ascent, chars.toList())
        return BitmapFontType.load(buffer, GlyphAtlas(null), definition, missing)
    }

    private fun BitmapFontType.assert(char: Char, advance: Float, right: Float = 8.0f, bottom: Float = 8.0f) {
        val glyph = this[char.code] as TextureGlyph
        assertEquals(glyph.advance, advance, "advance of $char")
        assertEquals(glyph.left, 0.0f)
        assertEquals(glyph.right, right, "right of $char")
        assertEquals(glyph.bottom, bottom, "bottom of $char")
    }

    fun `advances from the rightmost column`() {
        val font = load(intArrayOf(7, 4, 0, -1), chars = arrayOf(intArrayOf('a'.code, 'b'.code, 'c'.code, 'd'.code)))
        font.assert('a', 9.0f)
        font.assert('b', 6.0f)
        font.assert('c', 2.0f)
        font.assert('d', 1.0f)
    }

    fun `null cells are skipped and later duplicates win`() {
        val font = load(intArrayOf(2, 3, 5), chars = arrayOf(intArrayOf('a'.code, 0, 'a'.code)))
        font.assert('a', 7.0f)
        assertEquals(font.codePoints.size, 1)
    }

    fun `multiple rows`() {
        val font = load(IntArray(32) { it % 8 }, chars = arrayOf(IntArray(16) { 'A'.code + it }, IntArray(16) { 'a'.code + it }))
        font.assert('A', 2.0f)
        font.assert('H', 9.0f)
        font.assert('a', 2.0f)
        // the cells are copied in order into a 256 pixel page, 28 to a row: b, the 18th cell, is the 18th glyph of the first row
        val glyph = font['b'.code] as TextureGlyph
        assertEquals(glyph.uvStart.x * GlyphAtlas.PAGE_SIZE, 17 * 9 + GlyphAtlas.UV_INSET, 0.001f)
        assertEquals(glyph.uvStart.y * GlyphAtlas.PAGE_SIZE, GlyphAtlas.UV_INSET, 0.001f)
        assertEquals(glyph.uvEnd.y * GlyphAtlas.PAGE_SIZE, 8 - GlyphAtlas.UV_INSET, 0.001f)
        val page = (glyph.texture.loader as MemoryLoader).loader()
        assertEquals(page.size, Vec2i(GlyphAtlas.PAGE_SIZE))
        // its cell has opaque columns 0 and 1 in its middle row
        for (x in 0 until 8) assertEquals(page.getA(17 * 9 + x, 4), if (x <= 1) 0xFF else 0x00, "column $x")
        assertEquals(page.getA(17 * 9, 3), 0x00)
    }

    fun `cells of a texture larger than a page are split over pages`() {
        // 32 cells of 64 x 64 pixels in a 512 x 256 texture: 9 of 65 pixels wide cells fit a page, 3 x 3, so 4 pages
        val chars = arrayOf(IntArray(8) { 'A'.code + it }, IntArray(8) { 'I'.code + it }, IntArray(8) { 'Q'.code + it }, IntArray(8) { 'a'.code + it })
        val font = load(IntArray(32) { it % 64 }, width = 64, height = 64, ascent = 7, chars = chars)
        val pages = chars.flatMap { it.toList() }.map { (font[it] as TextureGlyph).texture }.distinct()
        assertEquals(pages.size, 4)
        for (page in pages) assertEquals((page.loader as MemoryLoader).loader().size, Vec2i(GlyphAtlas.PAGE_SIZE))
    }

    fun `12 px height`() {
        val font = load(intArrayOf(5), width = 8, height = 12, ascent = 10, chars = arrayOf(intArrayOf('ä'.code)))
        val glyph = font['ä'.code] as TextureGlyph
        assertEquals(glyph.advance, 7.0f)
        assertEquals(glyph.top, -3.0f)
        assertEquals(glyph.bottom, 9.0f)
    }

    private fun build(file: ByteArray): BitmapFontType {
        val assets = MemoryAssetsManager().apply { push("textures/font/sheet.png".toResourceLocation(), file) }
        val context = RenderContext::class.java.allocate().apply { this::system.forceSet(DummyRenderSystem(this)) }
        val build = FontBuild(assets, DummyFontTextureArray(context))
        return BitmapFontType.build(build, mapOf("file" to "minecraft:font/sheet.png", "ascent" to 7, "chars" to listOf("a")))
    }

    private fun BufferedImage.encode(format: String) = ByteArrayOutputStream().also { assertTrue(ImageIO.write(this, format, it)) }.toByteArray()

    fun `bitmap textures must be png`() {
        val jpeg = BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB).encode("jpg")
        assertThrows(Exception::class.java) { build(jpeg) }
    }

    fun `png with 16 bits per channel`() {
        val model = ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_sRGB), true, false, Transparency.TRANSLUCENT, DataBuffer.TYPE_USHORT)
        val image = BufferedImage(model, model.createCompatibleWritableRaster(8, 8), false, null)
        for (y in 0 until 8) for (x in 0 until 3) image.raster.setPixel(x, y, IntArray(4) { 0xFFFF })
        val font = build(image.encode("png"))
        assertEquals((font['a'.code] as TextureGlyph).advance, 4.0f)
    }

    private fun page(color: Int): TextureBuffer {
        val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, 0xFFFFFFFF.toInt()); image.setRGB(1, 0, color)
        return ((build(image.encode("png"))['a'.code] as TextureGlyph).texture.loader as MemoryLoader).loader()
    }

    fun `pages of white glyphs take one byte per pixel and are uploaded white`() {
        val page = page(0x80FFFFFF.toInt())
        assertEquals(page.data.capacity(), GlyphAtlas.PAGE_SIZE * GlyphAtlas.PAGE_SIZE)
        val layer = FontTextureArray.rgba(page)
        assertEquals(layer.getRGBA(0, 0).rgba, 0xFFFFFFFF.toInt())
        assertEquals(layer.getRGBA(1, 0).rgba, 0xFFFFFF80.toInt())
        assertEquals(layer.getA(2, 0), 0)
    }

    fun `pages of colored glyphs keep their colors`() {
        val layer = FontTextureArray.rgba(page(0x80FF0000.toInt()))
        assertEquals(layer.getRGBA(0, 0).rgba, 0xFFFFFFFF.toInt())
        assertEquals(layer.getRGBA(1, 0).rgba, 0xFF000080.toInt())
    }
}
