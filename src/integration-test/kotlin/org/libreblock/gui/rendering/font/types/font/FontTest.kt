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
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["font"])
class FontTest {

    private fun type(codePoint: Char, glyph: CodePointRenderer) = object : FontType {
        override val codePoints: IntSet = IntOpenHashSet.of(codePoint.code)
        override fun get(codePoint: Int) = if (codePoint in codePoints) glyph else null
    }

    fun `falls back to the next font in the stack`() {
        val primary = DummyCodePointRenderer(advance = 1.0f)
        val fallback = DummyCodePointRenderer(advance = 2.0f)
        val missing = DummyCodePointRenderer(advance = 3.0f)

        val font = Font(listOf(FontProvider(type('a', primary)), FontProvider(type('b', fallback))), missing)
        assertSame(font['a'.code], primary)
        assertSame(font['b'.code], fallback)
        assertSame(font['c'.code], missing)
    }
}
