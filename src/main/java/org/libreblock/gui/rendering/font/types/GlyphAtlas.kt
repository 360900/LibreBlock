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
import org.libreblock.gui.rendering.font.manager.FontBuild
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/** Packs the RGBA glyphs of bitmap fonts into [PAGE_SIZE] pixel pages, one pixel apart; pages of [white] glyphs keep only their alpha until the upload, a quarter of the memory */
class GlyphAtlas(private val build: FontBuild?, private val white: Boolean = false) {
    private var buffer: TextureBuffer? = null
    private var texture: Texture? = null
    private var x = 0
    private var y = 0
    private var row = 0
    val pages = ArrayList<Texture>()
    val sheets = ArrayList<GlyphSheet>()

    private fun page() {
        val buffer = if (white) A8Buffer(Vec2i(PAGE_SIZE), true) else RGBA8Buffer(Vec2i(PAGE_SIZE))
        val page = arrayOf<TextureBuffer?>(buffer)
        val texture = Texture(MemoryLoader { page[0]!!.also { page[0] = null } }, 0) // handed over once, so the pixels go once the layer is uploaded
        build?.let { it += texture }
        pages += texture
        sheets += GlyphSheet(texture, true)
        this.buffer = buffer; this.texture = texture
        x = 0; y = 0; row = 0
    }

    /** Adds the [width] x [height] pixels of [source] from [sourceX], [sourceY] */
    @Synchronized
    fun copy(source: TextureBuffer, sourceX: Int, sourceY: Int, width: Int, height: Int, advance: Float, oversample: Float, bearingLeft: Float, bearingTop: Float): TextureGlyph {
        if (buffer == null || x + width > PAGE_SIZE) {
            x = 0; y += row + SPACING; row = 0
        }
        if (buffer == null || y + height > PAGE_SIZE) page()
        buffer!!.put(source, Vec2i(sourceX, sourceY), Vec2i(x, y), Vec2i(width, height))
        val glyph = TextureGlyph(texture!!, uv(x + UV_INSET, y + UV_INSET, PAGE_SIZE).unsafe, uv(x + width - UV_INSET, y + height - UV_INSET, PAGE_SIZE).unsafe, advance, width, height, oversample, bearingLeft, bearingTop, 1.0f, 1.0f)
        x += width + SPACING
        row = maxOf(row, height)
        return glyph
    }

    companion object {
        const val SPACING = 1
        const val MAX_GLYPH_SIZE = 256
        /** The width and height of a glyph page and of a layer of the font texture array: as large as the largest glyph */
        const val PAGE_SIZE = MAX_GLYPH_SIZE
        const val UV_INSET = 0.01f

        fun uv(x: Float, y: Float, size: Int) = MVec2f(x / size, y / size)

        fun fits(width: Int, height: Int) = width <= MAX_GLYPH_SIZE && height <= MAX_GLYPH_SIZE

        fun CodePointRenderer.updateArray() {
            if (this is TextureGlyph) updateArray()
        }
    }
}
