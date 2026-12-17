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
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyFontTextureArray
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test
import java.awt.image.BufferedImage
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
        return BitmapFontType.load(buffer, Texture(MemoryLoader { buffer }), definition, missing)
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
        val glyph = font['b'.code] as TextureGlyph
        assertEquals(glyph.uvStart.y, 0.5f, 0.001f)
    }

    fun `12 px height`() {
        val font = load(intArrayOf(5), width = 8, height = 12, ascent = 10, chars = arrayOf(intArrayOf('ä'.code)))
        val glyph = font['ä'.code] as TextureGlyph
        assertEquals(glyph.advance, 7.0f)
        assertEquals(glyph.top, -3.0f)
        assertEquals(glyph.bottom, 9.0f)
    }

    fun `bitmap textures must be png`() {
        val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        val jpeg = ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
        val assets = MemoryAssetsManager().apply { push("textures/font/sheet.png".toResourceLocation(), jpeg) }
        val context = RenderContext::class.java.allocate().apply { this::system.forceSet(DummyRenderSystem(this)) }
        val build = FontBuild(assets, DummyFontTextureArray(context))
        assertThrows(Exception::class.java) {
            BitmapFontType.build(build, mapOf("file" to "minecraft:font/sheet.png", "ascent" to 7, "chars" to listOf("a")))
        }
    }
}
