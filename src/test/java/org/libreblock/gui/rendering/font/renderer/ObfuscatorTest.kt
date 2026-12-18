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
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.font.FilteredFont
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import it.unimi.dsi.fastutil.ints.IntOpenHashSet
import it.unimi.dsi.fastutil.ints.IntSet
import org.junit.jupiter.api.Test
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Obfuscation test vectors of data/nbt-text-components with font F. */
class ObfuscatorTest {
    private class Glyph(override val advance: Float) : CodePointRenderer {
        override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) = Unit
    }

    private class Provider(val glyphs: Map<Int, Glyph>) : FontType {
        override fun get(codePoint: Int) = glyphs[codePoint]
        override val codePoints get() = IntOpenHashSet(glyphs.keys)
    }

    private class CountingRandom : Random() {
        var draws = 0
        val picks = mutableListOf<Int>()

        override fun nextInt(bound: Int): Int {
            draws++
            return super.nextInt(bound).also { picks += it }
        }
    }

    private val glyphs = linkedMapOf(
        'a'.code to Glyph(5.0f), 'c'.code to Glyph(5.0f), 'd'.code to Glyph(4.2f), 'e'.code to Glyph(4.0f),
        ' '.code to Glyph(4.0f), 0x200C to Glyph(0.0f), 'x'.code to Glyph(40.0f),
    )
    private val font = Font(listOf(FontProvider(Provider(glyphs), emptyMap())), EmptyCodeRenderer(MissingGlyph.ADVANCE))

    private fun replace(codePoint: Int, original: CodePointRenderer? = glyphs[codePoint]): Pair<CodePointRenderer?, Int> {
        val random = CountingRandom()
        return Obfuscator(random).replace(font, codePoint, original!!) to random.draws
    }

    @Test
    fun `same rounded up width`() {
        val buckets = Obfuscator().buckets(font)
        assertEquals(setOf('a'.code, 'c'.code, 'd'.code), buckets[5].toSet())
        val (glyph, draws) = replace('a'.code)
        assertEquals(1, draws)
        assertTrue(glyph === glyphs['a'.code] || glyph === glyphs['c'.code] || glyph === glyphs['d'.code])
    }

    @Test
    fun `width 4 includes the space`() {
        assertEquals(setOf('e'.code, ' '.code), Obfuscator().buckets(font)[4].toSet())
        assertEquals(1, replace('e'.code).second)
    }

    @Test
    fun `space is never obfuscated`() {
        val (glyph, draws) = replace(' '.code)
        assertEquals(0, draws)
        assertSame(glyphs[' '.code], glyph)
    }

    @Test
    fun `zero width non joiner`() {
        val (glyph, draws) = replace(0x200C)
        assertEquals(1, draws)
        assertSame(glyphs[0x200C], glyph)
    }

    @Test
    fun `suspicious glyph becomes missing`() {
        val (glyph, draws) = replace('x'.code)
        assertEquals(1, draws)
        assertNull(glyph)
    }

    @Test
    fun `empty bucket draws nothing`() {
        val (glyph, draws) = replace('z'.code, Glyph(6.0f))
        assertEquals(0, draws)
        assertNull(glyph)
    }

    @Test
    fun `filtered font obfuscation uses the resource font width buckets`() {
        val manager = FontManager(font); val filtered = FilteredFont { manager }; val buckets = Obfuscator().buckets(filtered)
        assertEquals(setOf('a'.code, 'c'.code, 'd'.code), buckets[5].toSet()); assertEquals(setOf('e'.code, ' '.code), buckets[4].toSet()); assertEquals(setOf('x'.code), buckets[40].toSet())
        val random = CountingRandom(); val glyph = Obfuscator(random).replace(filtered, 'a'.code, filtered['a'.code]!!)
        assertEquals(1, random.draws)
        assertTrue(glyph === glyphs['a'.code] || glyph === glyphs['c'.code] || glyph === glyphs['d'.code])
    }

    @Test
    fun `filtered font obfuscation keeps suspicious glyph widths in the font table`() {
        val wide = Glyph(40.0f); val narrow = Glyph(5.0f)
        val two = Font(listOf(
            FontProvider(object : FontType {
                override val codePoints: IntSet = IntOpenHashSet(intArrayOf('s'.code, 'a'.code))
                override fun get(codePoint: Int) = when (codePoint) { 's'.code -> wide; 'a'.code -> narrow; else -> null }
            }),
            FontProvider(object : FontType {
                override val codePoints: IntSet = IntOpenHashSet(intArrayOf('s'.code, 'r'.code))
                override fun get(codePoint: Int) = if (codePoint == 's'.code) narrow else if (codePoint == 'r'.code) narrow else null
            }),
        ), EmptyCodeRenderer(MissingGlyph.ADVANCE))
        val filtered = FilteredFont { FontManager(two) }
        val buckets = Obfuscator().buckets(filtered)
        assertEquals(setOf('a'.code, 'r'.code), buckets[5].toSet()); assertEquals(setOf('s'.code), buckets[40].toSet())
        val random = CountingRandom(); val glyph = Obfuscator(random).replace(filtered, 's'.code, filtered['s'.code]!!)
        assertEquals(1, random.draws); assertSame(narrow, glyph)
    }
    private class SingleProvider(val glyph: Glyph) : FontType {
        override val codePoints: IntSet get() = IntOpenHashSet(intArrayOf('x'.code))
        override fun get(codePoint: Int) = if (codePoint == 'x'.code) glyph else null
    }

    @Test
    fun `filtered renderer rejects a suspicious replacement glyph`() {
        val provider = SingleProvider(Glyph(40.0f)); val random = CountingRandom()
        assertNull(Obfuscator(random).replace(provider, 'x'.code, provider.glyph)); assertEquals(1, random.draws)
    }
}
