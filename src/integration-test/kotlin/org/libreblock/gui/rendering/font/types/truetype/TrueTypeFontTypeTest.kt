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


package org.libreblock.gui.rendering.font.types.truetype

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import java.io.IOException
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.RasterizedCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyFontTextureArray
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["font"])
class TrueTypeFontTypeTest {
    private val missing = MissingGlyph.create(null)
    private val font = TrueTypeFontTypeTest::class.java.getResourceAsStream("/font/boxes.ttf")!!.readAllBytes()
    private val array = RenderContext::class.java.allocate().let { context ->
        context::system.forceSet(DummyRenderSystem(context))
        DummyFontTextureArray(context)
    }

    private fun load(vararg data: Pair<String, Any>, atlas: DynamicGlyphAtlas = DynamicGlyphAtlas(array)) = TrueTypeFontType.load(font, TrueTypeFontType.parse(mapOf("file" to "test:boxes.ttf", *data)), atlas, missing)

    private fun CodePointRenderer.draw() = render(Vec2f(), TextRenderProperties.DEFAULT, ChatColors.WHITE, null, false, false, 1.0f, DummyComponentConsumer(), null)

    fun `loads mapped glyphs`() {
        val type = load()
        assertEquals(type.codePoints, setOf(' '.code, 'A'.code, 'B'.code))
        assertTrue(type[' '.code] is EmptyCodeRenderer)
        val glyph = type['A'.code] as GlyphRenderer
        assertTrue(glyph.advance in 6.0f..7.0f, "advance ${glyph.advance}")
        assertTrue(glyph.pixelWidth in 4..6 && glyph.pixelHeight in 7..9, "size ${glyph.pixelWidth}x${glyph.pixelHeight}")
        assertEquals(glyph.oversample, 1.0f)
        assertEquals(glyph.boldOffset, 1.0f)
    }

    fun `oversample and shift`() {
        val plain = load()['B'.code] as GlyphRenderer
        val glyph = load("oversample" to 2.0, "shift" to listOf(1.0, 2.0))['B'.code] as GlyphRenderer
        assertEquals(glyph.oversample, 2.0f)
        assertEquals(glyph.advance, plain.advance, 0.5f)
        assertEquals(glyph.left, plain.left + 1.0f, 0.5f)
        assertEquals(glyph.top, plain.top + 2.0f, 0.5f)
    }

    fun `skipped code points`() {
        assertNull(load("skip" to listOf("A", "B"))['A'.code])
    }

    /** A new array, so its pages and uploads are only those of one test */
    private fun array() = DummyFontTextureArray(array.context)

    /** The left pixel column of [glyph] in its page */
    private fun column(glyph: CodePointRenderer) = Math.round((glyph as RasterizedCodePointRenderer).uvStart.x * DynamicGlyphAtlas.PAGE_SIZE - GlyphAtlas.UV_INSET)

    fun `glyphs are rasterized once, when first drawn`() {
        val array = array()
        val type = load(atlas = DynamicGlyphAtlas(array))
        val a = type['A'.code]!!
        val b = type['B'.code]!!
        array.flush()
        assertEquals(array.added, emptyList<Int>(), "reading the metrics rasterizes nothing")
        assertEquals(array.written, emptyList<Int>())
        a.draw()
        array.flush()
        assertEquals(array.added.size, 1)
        assertEquals(array.written, array.added)
        // drawing it again changes no page
        a.draw()
        assertSame(type['A'.code], a)
        array.flush()
        assertEquals(array.written, array.added)
        b.draw()
        array.flush()
        assertEquals(array.written, List(2) { array.added[0] })
        // B is placed right after the only copy of A
        assertEquals(column(a), 0)
        assertEquals(column(b), (a as GlyphRenderer).pixelWidth + GlyphAtlas.SPACING)
        type.close()
    }

    fun `glyphs drawn from many threads are rasterized once`() {
        val array = array()
        val type = load(atlas = DynamicGlyphAtlas(array))
        val threads = 8
        val barrier = CyclicBarrier(threads)
        val executor = Executors.newFixedThreadPool(threads)
        val uvs = try {
            List(threads) {
                executor.submit<List<Any>> {
                    barrier.await()
                    List(200) { index ->
                        val glyph = type[if (index % 2 == 0) 'A'.code else 'B'.code]!!
                        glyph.draw()
                        (glyph as RasterizedCodePointRenderer).uvStart
                    }
                }
            }.map { it.get(1, TimeUnit.MINUTES) }
        } finally {
            executor.shutdownNow()
        }
        for (thread in uvs) assertEquals(thread, uvs[0])
        // both glyphs share one page, uploaded once; a second copy of either would push the later one further right
        array.flush()
        assertEquals(array.added.size, 1)
        assertEquals(array.written, array.added)
        val a = type['A'.code]!!
        val b = type['B'.code]!!
        val (first, second) = if (column(a) == 0) a to b else b to a
        assertEquals(column(first), 0)
        assertEquals(column(second), (first as GlyphRenderer).pixelWidth + GlyphAtlas.SPACING)
        type.close()
    }

    /** The sheets of a font are those it drew into since the atlas was last rebuilt */
    fun `sheets are forgotten when the atlas is rebuilt`() {
        val array = array()
        val atlas = DynamicGlyphAtlas(array)
        val type = load(atlas = atlas)
        val other = load(atlas = atlas)
        assertEquals(type.sheets(), emptyList<Any>())
        type['A'.code]!!.draw()
        assertEquals(type.sheets().size, 1)
        atlas.clear()
        assertEquals(type.sheets(), emptyList<Any>(), "the glyphs of the font are gone with the rebuild")
        other['B'.code]!!.draw()
        assertEquals(other.sheets().size, 1)
        assertEquals(type.sheets(), emptyList<Any>(), "a page drawn into by another font after the rebuild")
        type['A'.code]!!.draw()
        assertEquals(type.sheets().map { it.texture }, other.sheets().map { it.texture })
        type.close()
        other.close()
    }

    fun `a closed font draws the missing glyph and rasterizes nothing`() {
        val array = array()
        val type = load(atlas = DynamicGlyphAtlas(array))
        val glyph = type['A'.code]!!
        type.close()
        type.close()
        glyph.draw()
        array.flush()
        assertEquals(array.added, emptyList<Int>())
        assertEquals(array.written, emptyList<Int>())
        assertSame((glyph as RasterizedCodePointRenderer).texture, (missing as RasterizedCodePointRenderer).texture)
    }

    fun `not a true type font`() {
        assertThrows(IOException::class.java) { TrueTypeFontType.load(ByteArray(64), TrueTypeFontType.parse(mapOf("file" to "test:a.ttf")), DynamicGlyphAtlas(array), missing) }
    }
}
