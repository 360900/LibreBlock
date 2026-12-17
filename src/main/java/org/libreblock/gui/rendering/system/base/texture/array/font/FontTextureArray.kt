/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.array.TextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

abstract class FontTextureArray(
    val context: RenderContext,
    val resolution: Int,
    val compression: FontCompressions,
) : TextureArray {
    /** The texture unit of the glyph pages */
    abstract val index: Int
    protected var textures: List<Texture> = emptyList()
        private set
    var state: TextureArrayStates = TextureArrayStates.PREPARING
        protected set

    /** Decodes [pages] for an upload; needs no GL context */
    open fun prepare(pages: List<Texture>) {
        pages.parallelStream().forEach { it.load(context) }
    }

    /** The pages of the first [upload] */
    fun replace(pages: List<Texture>) {
        textures = pages
        state = TextureArrayStates.PREPARING
    }

    override fun upload(latch: AbstractLatch?) = swap(textures)

    /** Uploads [pages] in place of the uploaded ones, which stay in use if it throws */
    fun swap(pages: List<Texture>) {
        upload(pages)
        textures = pages
        state = TextureArrayStates.UPLOADED
    }

    /** Uploads [pages] to a new array, used only once all of them are uploaded */
    protected abstract fun upload(pages: List<Texture>)

    companion object {

        /** Glyph textures as RGBA: colored glyphs keep their colors, grayscale coverage goes into all four channels */
        fun rgba(buffer: TextureBuffer): RGBA8Buffer {
            if (buffer is RGBA8Buffer) return buffer
            val output = RGBA8Buffer(buffer.size)
            if (buffer is A8Buffer) {
                val pixels = buffer.size.x * buffer.size.y
                val coverage = ByteArray(pixels).also { buffer.data.get(0, it) }
                val rgba = ByteArray(pixels * 4)
                for (index in 0 until pixels) {
                    val value = coverage[index]
                    rgba[index * 4] = value; rgba[index * 4 + 1] = value; rgba[index * 4 + 2] = value; rgba[index * 4 + 3] = value
                }
                output.data.put(0, rgba)
                return output
            }
            for (y in 0 until buffer.size.y) {
                for (x in 0 until buffer.size.x) {
                    val coverage = buffer.getA(x, y)
                    output.setRGBA(x, y, coverage, coverage, coverage, coverage)
                }
            }
            return output
        }
    }
}
