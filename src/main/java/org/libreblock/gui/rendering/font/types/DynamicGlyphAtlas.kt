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

package org.libreblock.gui.rendering.font.types

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.GlyphAtlas.Companion.SPACING
import org.libreblock.gui.rendering.font.types.GlyphAtlas.Companion.UV_INSET
import org.libreblock.gui.rendering.font.types.GlyphAtlas.Companion.uv
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/** Packs glyphs rendered on their first draw into pages of [array], one pixel apart; only the pixels of each glyph are uploaded */
class DynamicGlyphAtlas(private val array: FontTextureArray) {
    private val pages = ArrayList<Texture>()
    private var generation = -1
    private var page = -1
    private var x = 0
    private var y = 0
    private var row = 0
    private var epoch = 0

    /** Changes when the rendered glyphs are dropped: by [clear], or when the array was uploaded again */
    @Synchronized
    fun epoch(): Int {
        if (pages.isNotEmpty() && generation != array.generation) {
            pages.clear()
            page = -1
            epoch++
        }
        return epoch
    }

    /** Drops every rendered glyph; their pages are cleared and used again */
    @Synchronized
    fun clear() {
        epoch++
        page = -1
    }

    private fun next() {
        page++
        x = 0; y = 0; row = 0
        if (page < pages.size) {
            array.clear(pages[page])
            return
        }
        generation = array.generation
        pages += array.page()
    }

    /** Adds a glyph of [width] x [height] pixels, [pixel] returns the coverage of a pixel */
    @Synchronized
    fun add(width: Int, height: Int, advance: Float, oversample: Float, bearingLeft: Float, bearingTop: Float, boldOffset: Float, shadowOffset: Float, pixel: (x: Int, y: Int) -> Int): TextureGlyph {
        epoch()
        val size = array.pageSize
        if (page < 0 || x + width > size) {
            x = 0; y += row + SPACING; row = 0
        }
        if (page < 0 || y + height > size) next()
        val glyph = A8Buffer(Vec2i(width, height))
        for (pixelY in 0 until height) {
            for (pixelX in 0 until width) {
                val alpha = pixel(pixelX, pixelY)
                if (alpha != 0) glyph.setA(pixelX, pixelY, alpha)
            }
        }
        val texture = pages[page]
        array.write(texture, x, y, glyph)
        val result = TextureGlyph(texture, uv(x + UV_INSET, y + UV_INSET, size).unsafe, uv(x + width - UV_INSET, y + height - UV_INSET, size).unsafe, advance, width, height, oversample, bearingLeft, bearingTop, boldOffset, shadowOffset)
        result.updateArray()
        x += width + SPACING
        row = maxOf(row, height)
        return result
    }
}
