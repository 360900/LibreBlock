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


package org.libreblock.gui.rendering.font.types

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.RenderUtil.fixUVEnd
import org.libreblock.gui.rendering.RenderUtil.fixUVStart
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/**
 * Packs grayscale glyphs into pages, one pixel apart
 */
class GlyphAtlas(
    private val array: FontTextureArray?,
    private val size: Int = 1024,
) {
    private var buffer: A8Buffer? = null
    private var texture: Texture? = null
    private var x = 0
    private var y = 0
    private var row = 0
    val pages = ArrayList<Texture>()

    private fun page() {
        val buffer = A8Buffer(Vec2i(size))
        val texture = Texture(MemoryLoader { buffer }, 0)
        array?.push(texture)
        pages += texture
        this.buffer = buffer; this.texture = texture
        x = 0; y = 0; row = 0
    }

    /** Adds a glyph of [width] x [height] pixels, [pixel] returns whether a pixel is set */
    @Synchronized
    fun add(width: Int, height: Int, advance: Float, oversample: Float, bearingLeft: Float, bearingTop: Float, boldOffset: Float, shadowOffset: Float, pixel: (x: Int, y: Int) -> Int): TextureGlyph {
        if (buffer == null || x + width > size) {
            x = 0; y += row + SPACING; row = 0
        }
        if (buffer == null || y + height > size) page()
        val buffer = this.buffer!!
        for (pixelY in 0 until height) {
            for (pixelX in 0 until width) {
                val alpha = pixel(pixelX, pixelY)
                if (alpha != 0) buffer.setA(x + pixelX, y + pixelY, alpha)
            }
        }
        val glyph = TextureGlyph(texture!!, uv(x, y, size).apply { fixUVStart() }.unsafe, uv(x + width, y + height, size).apply { fixUVEnd() }.unsafe, advance, width, height, oversample, bearingLeft, bearingTop, boldOffset, shadowOffset)
        x += width + SPACING
        row = maxOf(row, height)
        return glyph
    }

    companion object {
        const val SPACING = 1
        const val MAX_GLYPH_SIZE = 256

        fun uv(x: Int, y: Int, size: Int) = MVec2f(x.toFloat() / size, y.toFloat() / size)

        fun fits(width: Int, height: Int) = width <= MAX_GLYPH_SIZE && height <= MAX_GLYPH_SIZE

        fun CodePointRenderer.updateArray() {
            if (this is TextureGlyph) updateArray()
        }
    }
}
