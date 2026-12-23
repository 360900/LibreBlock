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


package org.libreblock.gui.rendering.font.types.font

import it.unimi.dsi.fastutil.ints.IntOpenHashSet
import it.unimi.dsi.fastutil.ints.IntSet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer.Companion.isSuspicious
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import java.io.IOException

class FontSelectionTest {
    private val missing = EmptyCodeRenderer(6.0f)

    private fun provider(vararg glyphs: Pair<Char, CodePointRenderer>) = object : FontType {
        private val map = glyphs.associate { (char, glyph) -> char.code to glyph }
        override val codePoints: IntSet = IntOpenHashSet(map.keys)
        override fun get(codePoint: Int) = map[codePoint]
    }

    @Test
    fun `suspicious advances`() {
        assertEquals(listOf(false, false, true, true, true), listOf(0.0f, 31.0f, 31.5f, 32.0f, -0.5f).map { EmptyCodeRenderer(it).isSuspicious() })
        assertFalse(EmptyCodeRenderer(-0.0f).isSuspicious())
        assertFalse(EmptyCodeRenderer(31.0f, 0.5f, 0.5f).isSuspicious())
        assertTrue(EmptyCodeRenderer(32.0f, 0.5f, 0.5f).isSuspicious())
    }

    @Test
    fun `filtered lookup skips suspicious glyphs`() {
        val wide = EmptyCodeRenderer(40.0f)
        val narrow = EmptyCodeRenderer(6.0f)
        val font = Font(listOf(FontProvider(provider('q' to wide)), FontProvider(provider('q' to narrow, 'z' to EmptyCodeRenderer(6.0f)))), missing)
        assertSame(wide, font['q'.code])
        assertSame(narrow, font.getFiltered('q'.code))
    }

    @Test
    fun `shadowed providers are pruned`() {
        val wide = EmptyCodeRenderer(40.0f)
        val shadowed = provider('q' to EmptyCodeRenderer(6.0f))
        val font = Font(listOf(FontProvider(provider('q' to wide)), FontProvider(shadowed)), missing)
        assertSame(missing, font.getFiltered('q'.code))
        assertFalse(shadowed in font.active)
        assertEquals(6.0f, font.getFiltered('q'.code).advance)
    }

    @Test
    fun `provider filters follow the options`() {
        val normal = EmptyCodeRenderer(5.0f)
        val uniform = EmptyCodeRenderer(9.0f)
        val font = Font(listOf(FontProvider(provider('a' to normal), mapOf(FontOptions.UNIFORM to false)), FontProvider(provider('a' to uniform))), missing)
        assertSame(normal, font['a'.code])
        font.update(setOf(FontOptions.UNIFORM))
        assertSame(uniform, font['a'.code])
        val japanese = Font(listOf(FontProvider(provider('a' to normal), mapOf(FontOptions.JAPANESE_VARIANTS to true))), missing, setOf(FontOptions.UNIFORM))
        assertSame(missing, japanese['a'.code])
        japanese.update(setOf(FontOptions.JAPANESE_VARIANTS))
        assertSame(normal, japanese['a'.code])
    }

    @Test
    fun `a glyph failing to load makes the font missing until it is hidden again`() {
        val bitmap = EmptyCodeRenderer(5.0f)
        val failing = object : FontType {
            override val codePoints: IntSet = IntOpenHashSet(intArrayOf('a'.code, 'b'.code))
            override fun get(codePoint: Int) = if (codePoint == 'a'.code) throw IOException("Broken glyph") else EmptyCodeRenderer(7.0f)
        }
        val font = Font(listOf(FontProvider(provider(' ' to EmptyCodeRenderer(4.0f))), FontProvider(provider('a' to bitmap), mapOf(FontOptions.UNIFORM to false)), FontProvider(failing)), missing)
        assertSame(bitmap, font['a'.code])
        assertEquals(7.0f, font['b'.code].advance)
        assertThrows(IOException::class.java) { font.update(setOf(FontOptions.UNIFORM)) }
        for (char in "ab ") {
            assertSame(missing, font[char.code])
            assertSame(missing, font.getFiltered(char.code))
        }
        assertTrue(font.active.isEmpty())
        assertTrue(font.widths.isEmpty())
        font.update(emptySet())
        assertSame(bitmap, font['a'.code])
        assertEquals(4.0f, font[' '.code].advance)
    }

    @Test
    fun `obfuscation widths`() {
        val font = Font(listOf(FontProvider(provider('a' to EmptyCodeRenderer(5.5f), 'b' to EmptyCodeRenderer(6.0f), 'c' to missing))), missing)
        assertEquals(listOf('a'.code, 'b'.code), font.widths[6]!!.sorted())
        assertEquals(1, font.widths.size)
    }

    @Test
    fun `missing font`() {
        val font = Font(emptyList(), missing)
        assertSame(missing, font[' '.code])
        assertSame(missing, font[0x10FFFF])
    }
}
