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

/**
 * Packs glyphs rendered on their first draw into [PAGE_SIZE] pixel pages of [array], one pixel apart.
 * Glyphs may be added from any thread: they are drawn into a buffer of their page, and [upload] sends the rows that changed since the last upload to the GPU,
 * once per page, on the render thread. A page drops its buffer once it is full and uploaded, or once its glyphs are dropped.
 * Shaders of resource packs read the glyphs of an atlas with [intensity] from the red channel alone.
 */
class DynamicGlyphAtlas(private val array: FontTextureArray, private val intensity: Boolean = false) {
    private val pages = ArrayList<Page>()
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
            // the pages of an earlier upload are gone with it, so their pixels are not kept either
            for (page in pages) page.release()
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
        for (page in pages) page.release()
    }

    private fun next() {
        pages.getOrNull(page)?.let { it.full = true; if (!it.dirty) it.release() }
        if (page + 1 < pages.size) {
            pages[page + 1].reset()
        } else {
            // the new page is taken first: if the array has no room for it, this atlas stays as it was
            val texture = array.page(intensity)
            generation = array.generation
            pages += Page(texture).apply { reset() }
        }
        page++
        x = 0; y = 0; row = 0
    }

    /** Adds a glyph of [width] x [height] pixels, [pixel] returns the coverage of a pixel */
    @Synchronized
    fun add(width: Int, height: Int, advance: Float, oversample: Float, bearingLeft: Float, bearingTop: Float, boldOffset: Float, shadowOffset: Float, pixel: (x: Int, y: Int) -> Int): TextureGlyph {
        epoch()
        if (page < 0 || x + width > PAGE_SIZE) {
            x = 0; y += row + SPACING; row = 0
        }
        if (page < 0 || y + height > PAGE_SIZE) next()
        val page = pages[page]
        val buffer = page.buffer!!
        for (pixelY in 0 until height) {
            for (pixelX in 0 until width) {
                val alpha = pixel(pixelX, pixelY)
                if (alpha != 0) buffer.setA(x + pixelX, y + pixelY, alpha)
            }
        }
        page.touch(y, y + height)
        val result = TextureGlyph(page.texture, uv(x + UV_INSET, y + UV_INSET, PAGE_SIZE).unsafe, uv(x + width - UV_INSET, y + height - UV_INSET, PAGE_SIZE).unsafe, advance, width, height, oversample, bearingLeft, bearingTop, boldOffset, shadowOffset)
        result.updateArray()
        x += width + SPACING
        row = maxOf(row, height)
        array.changed(this)
        return result
    }

    /** The pages of the current upload of the array */
    @Synchronized
    fun sheets(): List<GlyphSheet> = if (generation != array.generation) emptyList() else pages.map { it.sheet }

    /** Uploads the changed rows of every page, one upload per changed page; on the render thread */
    fun upload() {
        val uploads = synchronized(this) {
            // pages of an earlier upload of the array are dropped by the next glyph
            if (generation != array.generation) return
            pages.mapNotNull { it.take() }
        }
        for ((texture, y, rows) in uploads) array.write(texture, y, rows)
    }

    private data class Upload(val texture: Texture, val y: Int, val rows: A8Buffer)

    private class Page(val texture: Texture) {
        val sheet = GlyphSheet(texture, false)
        var buffer: A8Buffer? = null
        var full = false
        private var start = 0
        private var end = 0
        val dirty get() = end > start

        /** Empties the page; all of it is uploaded with its first glyph */
        fun reset() {
            buffer = A8Buffer(Vec2i(PAGE_SIZE), ByteArray(PAGE_SIZE * PAGE_SIZE))
            full = false
            start = 0; end = PAGE_SIZE
        }

        fun release() {
            buffer = null
            start = 0; end = 0
        }

        fun touch(from: Int, to: Int) {
            if (!dirty) {
                start = from; end = to
                return
            }
            start = minOf(start, from); end = maxOf(end, to)
        }

        /** The rows changed since the last call */
        fun take(): Upload? {
            val buffer = buffer ?: return null
            val upload = if (dirty) {
                val rows = ByteArray((end - start) * PAGE_SIZE)
                buffer.data.get(start * PAGE_SIZE, rows)
                Upload(texture, start, A8Buffer(Vec2i(PAGE_SIZE, end - start), rows))
            } else null
            start = 0; end = 0
            if (full) this.buffer = null
            return upload
        }
    }

    companion object {
        /** The width and height of a page, as large as the largest glyph and a layer of the array */
        const val PAGE_SIZE = GlyphAtlas.PAGE_SIZE
    }
}
