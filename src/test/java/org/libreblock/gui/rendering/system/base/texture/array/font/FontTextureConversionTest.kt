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

package org.libreblock.gui.rendering.system.base.texture.array.font

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import java.util.Random

/** Grayscale glyph coverage goes into all four channels; the bulk conversion and the padded upload copy give the bytes of the per-pixel path. */
class FontTextureConversionTest {

    private fun bytes(buffer: RGBA8Buffer) = ByteArray(buffer.size.x * buffer.size.y * 4).also { buffer.data.get(0, it) }

    @Test
    fun `coverage in all channels`() {
        val random = Random(3L)
        val size = Vec2i(37, 19)
        val coverage = A8Buffer(size).apply { for (y in 0 until size.y) for (x in 0 until size.x) setA(x, y, random.nextInt(256)) }
        val rgba = FontTextureArray.rgba(coverage)
        val expected = RGBA8Buffer(size).apply { for (y in 0 until size.y) for (x in 0 until size.x) coverage.getA(x, y).let { setRGBA(x, y, it, it, it, it) } }
        assertEquals(size, rgba.size)
        assertArrayEquals(bytes(expected), bytes(rgba))
    }

    @Test
    fun `white glyphs keep their color`() {
        val random = Random(4L)
        val size = Vec2i(37, 19)
        val alpha = A8Buffer(size, true).apply { for (y in 0 until size.y) for (x in 0 until size.x) setA(x, y, random.nextInt(256)) }
        val expected = RGBA8Buffer(size).apply { for (y in 0 until size.y) for (x in 0 until size.x) setRGBA(x, y, 0xFF, 0xFF, 0xFF, alpha.getA(x, y)) }
        assertArrayEquals(bytes(expected), bytes(FontTextureArray.rgba(alpha)))
    }

    @Test
    fun `rgba glyphs stay as they are`() {
        val buffer = RGBA8Buffer(Vec2i(4, 4))
        assertEquals(buffer, FontTextureArray.rgba(buffer))
    }

    @Test
    fun `padding a glyph to the layer height copies its rows`() {
        val random = Random(5L)
        val glyph = RGBA8Buffer(Vec2i(16, 9)).apply { for (y in 0 until 9) for (x in 0 until 16) setRGBA(x, y, random.nextInt(256), random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        val expected = glyph.create(Vec2i(16, 32)).also { it.put(glyph, Vec2i.EMPTY, Vec2i.EMPTY, glyph.size) } as RGBA8Buffer
        val actual = glyph.create(Vec2i(16, 32)).also { it.data.put(0, glyph.data, 0, glyph.size.x * glyph.size.y * 4) } as RGBA8Buffer
        assertArrayEquals(bytes(expected), bytes(actual))
    }
}
