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
package org.libreblock.gui.rendering.font.renderer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.FilteredFont
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.util.KUtil.toResourceLocation

/** Obfuscated glyphs drawn by the text renderer: test vectors of rendering/text statement 31 (font T, with a, c and e as visible bitmap glyphs). */
class ObfuscatedDrawingTest {
    private val missing = MissingGlyph.create(null)

    /** Cells a, c and e of 8 × 8: a and c 4 opaque columns (advance 5), e 3 (advance 4) */
    private val buffer = RGBA8Buffer(Vec2i(24, 8)).apply {
        for ((cell, width) in listOf(4, 4, 3).withIndex()) for (x in 0 until width) setRGBA(cell * 8 + x, 0, 0xFF, 0xFF, 0xFF, 0xFF)
    }
    private val bitmap = BitmapFontType.load(buffer, GlyphAtlas(null, colored = true), BitmapFontType.Definition("font/t.png".toResourceLocation(), 8, 7, listOf("ace".codePoints().toArray())), missing)
    private val fonts = FontManager(Font(listOf(FontProvider(bitmap), FontProvider(EmptyFontType.of(' '.code to 4.0f))), missing))

    private class Recorder : CharVertexConsumer {
        val cells = ArrayList<Char>()
        override fun layer(z: Float) = Unit
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            // the 8 pixel cells sit side by side in their glyph page, one pixel apart
            cells += "ace"[Math.round(uvStart.x * GlyphAtlas.PAGE_SIZE / 9.0f)]
        }
    }

    /** The glyphs drawn for obfuscated [text], one entry per frame ('-' for a blank glyph) */
    private fun frames(text: String, count: Int = 200): Set<Char> {
        val properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false)
        return List(count) {
            val component = TextComponent(text).obfuscate()
            val info = TextRenderInfo(Vec2f.MAX)
            ChatComponentRenderer.render(TextOffset(), fonts, properties, info, null, null, component)
            info.rewind()
            val recorder = Recorder()
            ChatComponentRenderer.render(TextOffset(), fonts, properties, info, recorder, null, component)
            recorder.cells.singleOrNull() ?: '-'
        }.toSet()
    }

    @Test
    fun `a becomes a or c`() {
        assertEquals(setOf('a', 'c'), frames("a"))
    }

    @Test
    fun `e becomes e or a blank space`() {
        assertEquals(setOf('e', '-'), frames("e"))
    }

    @Test
    fun `a space stays a space`() {
        assertEquals(setOf('-'), frames(" "))
    }

    @Test
    fun `click hit testing obfuscates while width measurement does not`() {
        val fonts = FontManager(Font(listOf(FontProvider(EmptyFontType.of('a'.code to 5.0f, 'd'.code to 4.2f))), missing))
        val component = TextComponent("a").obfuscate()
        val hit = mutableSetOf<Float>()
        repeat(100) { val info = TextRenderInfo(Vec2f.MAX); ChatComponentRenderer.render(TextOffset(), fonts, TextRenderProperties(hitTest = true), info, null, null, component); hit += info.size.x }
        assertEquals(setOf(5.0f, 4.2f), hit)
        val info = TextRenderInfo(Vec2f.MAX); ChatComponentRenderer.render(TextOffset(), fonts, TextRenderProperties(measure = true), info, null, null, component); assertEquals(5.0f, info.size.x)
    }

    @Test
    fun `filtered chat input uses its own obfuscation random state and buckets`() {
        val fonts = FontManager(Font(listOf(FontProvider(EmptyFontType.of('a'.code to 5.0f, 'c'.code to 5.0f))), missing))
        val unfiltered = fonts.default
        val filtered = FilteredFont { fonts }; assertTrue(fonts.obfuscator.random(unfiltered) !== fonts.obfuscator.random(filtered))
        val expected = java.util.Random(123).nextInt()
        fonts.obfuscator.random(unfiltered).setSeed(123); fonts.obfuscator.random(filtered).setSeed(123)
        val picks = List(20) { fonts.obfuscate(filtered, 'a'.code, filtered['a'.code]!!) }.toSet()
        assertTrue(picks.none { it === fonts.missingGlyph })
        fonts.obfuscator.random(unfiltered).setSeed(123); fonts.obfuscate(filtered, 'a'.code, filtered['a'.code]!!); assertEquals(expected, fonts.obfuscator.random(unfiltered).nextInt())
    }

    @Test
    fun `every unfiltered font draws from the renderer random`() {
        val fonts = FontManager(Font(listOf(FontProvider(EmptyFontType.of('a'.code to 5.0f, 'c'.code to 5.0f))), missing))
        val other = Font(listOf(FontProvider(EmptyFontType.of('a'.code to 5.0f, 'c'.code to 5.0f))), missing)
        val first = fonts.obfuscator.random(fonts.default)
        assertTrue(first === fonts.obfuscator.random(other))
        val expected = java.util.Random(7).apply { nextInt(2) }.nextInt()
        first.setSeed(7)
        fonts.obfuscate(other, 'a'.code, other['a'.code]!!)
        assertEquals(expected, first.nextInt())
    }

    @Test
    fun `an obfuscated object of an unknown atlas draws no random number`() {
        val fonts = FontManager(Font(listOf(FontProvider(EmptyFontType.of('a'.code to 6.0f))), missing))
        fonts.objects = { ObjectCodePointRenderer.MISSING }
        val component = ChatComponent.ofTree(mapOf("object" to "atlas", "atlas" to "foo:bar", "sprite" to "baz:qux", "obfuscated" to true), null, null, false)
        val expected = java.util.Random(5).nextInt()
        fonts.obfuscator.random(fonts.default).setSeed(5)
        val info = TextRenderInfo(Vec2f.MAX); ChatComponentRenderer.render(TextOffset(), fonts, TextRenderProperties(hitTest = true), info, null, null, component)
        assertEquals(expected, fonts.obfuscator.random(fonts.default).nextInt())
    }
}
