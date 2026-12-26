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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.system.base.texture.array.TextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.ByteOrder
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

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

    /** The most layers of one array before [upload] knows those of the GPU */
    protected open val arrayLayers: Int get() = ShaderTextureIds.MAX_LAYERS

    /** Decodes [pages] and gives them render data before [upload], without a GL context; refuses pages larger than [resolution], which would be cut off */
    open fun prepare(pages: List<Texture>) {
        pages.parallelStream().forEach { it.load(context) }
        for ((index, page) in pages.withIndex()) {
            val size = page.size
            require(size.x <= resolution && size.y <= resolution) { "Glyph page $index is ${size.x} x ${size.y} pixels, larger than the $resolution pixel layers of the font texture array" }
        }
        val each = arrayLayers
        for ((index, page) in pages.withIndex()) place(page, index / each, index % each, uvEnd(page.size, resolution))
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
        synchronized(this) {
            textures = pages
            dynamic.clear()
            intensity.clear()
            generation++
            uploaded()
        }
        state = TextureArrayStates.UPLOADED
    }

    /** Uploads [pages] to a new array, used only once all of them are uploaded; throws, keeping the uploaded array, if the GPU can not hold them */
    protected abstract fun upload(pages: List<Texture>)

    /** The array of the last [upload] replaces the previous one; under the lock of this array */
    protected open fun uploaded() = Unit

    /** The texture units of the glyph pages, as a mask of their bits */
    open val units: Int get() = 1 shl index

    private val pending = ConcurrentLinkedQueue<() -> Unit>()
    private val dynamic = IdentityHashMap<Texture, Int>()
    /** The layers, in the sequence of all, whose glyphs are only an intensity */
    private val intensity: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val changed = ConcurrentHashMap.newKeySet<DynamicGlyphAtlas>()
    private val flushing = Any()

    /** Changes with every upload: the pages added after an upload only belong to its array */
    @Volatile
    var generation = 0
        private set

    /** Whether the texture with the shader [id] is a page of glyphs that are only an intensity */
    fun intensity(id: Int): Boolean {
        if (intensity.isEmpty()) return false
        val layer = layer(ShaderTextureIds.array(id), ShaderTextureIds.layer(id))
        return layer >= 0 && layer in intensity
    }

    /** The place in the sequence of all layers of [layer] in its [array], -1 if that holds no glyph pages */
    protected open fun layer(array: Int, layer: Int) = if (array == index) layer else -1

    /** An empty page of [DynamicGlyphAtlas.PAGE_SIZE] pixels behind the uploaded ones, filled by a [DynamicGlyphAtlas] */
    @Synchronized
    fun page(intensity: Boolean = false): Texture {
        val size = Vec2i(DynamicGlyphAtlas.PAGE_SIZE)
        val page = Texture(MemoryLoader { A8Buffer(size) }, 0)
        page.load(context)
        page.data = TextureData.NULL
        val layer = textures.size + dynamic.size
        assign(page, layer, uvEnd(size, resolution))
        dynamic[page] = layer
        if (intensity) this.intensity += layer
        post { add(layer) }
        return page
    }

    /** [atlas] has pages to upload; they are uploaded by the next [flush] */
    fun changed(atlas: DynamicGlyphAtlas) {
        changed += atlas
    }

    /** Writes [rows] into [page], from its row [y]; on the render thread */
    fun write(page: Texture, y: Int, rows: TextureBuffer) {
        val layer = synchronized(this) { dynamic[page] } ?: return
        write(layer, 0, y, rows)
    }

    private fun post(action: () -> Unit) {
        val generation = generation
        pending += { if (generation == this.generation) action() }
    }

    /** Adds the new layers and uploads the changed pages, in order; on the render thread before the glyph pages are drawn */
    fun flush() {
        synchronized(flushing) {
            while (true) pending.poll()?.invoke() ?: break
            while (true) {
                val atlas = changed.firstOrNull() ?: break
                changed -= atlas
                atlas.upload()
            }
        }
    }

    /** The RGBA pixels of the uploaded layer of [page], copied from the GPU; null when it holds no layer. On the render thread */
    open fun read(page: Texture): RGBA8Buffer? = null

    /** The RGBA pixels of the uploaded layers of [pages], by page; pages without a layer are left out, and so are those whose layer can not be read back, with a warning. On the render thread */
    open fun read(pages: Collection<Texture>): Map<Texture, RGBA8Buffer> {
        val read = IdentityHashMap<Texture, RGBA8Buffer>()
        for (page in pages) {
            try {
                read(page)?.let { read[page] = it }
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Could not read back the font page $page: $error" }
            }
        }
        return read
    }

    /** Gives a [page] of the next upload its [layer] in its [array] until [upload] places it; [uvEnd] is the part of the layer it covers, null if all of it */
    protected abstract fun place(page: Texture, array: Int, layer: Int, uvEnd: Vec2f?)

    /** Gives [page], added after the upload, its [layer] in the sequence of all layers, before the layer exists */
    protected abstract fun assign(page: Texture, layer: Int, uvEnd: Vec2f?)

    /** Makes room for [layer]; its pixels are written before they are drawn */
    protected abstract fun add(layer: Int)

    protected abstract fun write(layer: Int, x: Int, y: Int, glyph: TextureBuffer)

    companion object {

        /** The part of a layer of [layer] pixels that a page of [size] pixels covers from its top left corner, null if all of it */
        fun uvEnd(size: Vec2i, layer: Int) = if (size.x == layer && size.y == layer) null else Vec2f(size) / layer

        /** Glyph textures as RGBA: colored and white glyphs keep their colors, grayscale coverage goes into all four channels */
        fun rgba(buffer: TextureBuffer): RGBA8Buffer {
            if (buffer is RGBA8Buffer) return buffer
            val output = RGBA8Buffer(buffer.size)
            if (buffer is A8Buffer) {
                val pixels = buffer.size.x * buffer.size.y
                val coverage = ByteArray(pixels).also { buffer.data.get(0, it) }
                // whole pixels at once: a pack with hundreds of pages converts them all within the frame that uploads them
                val rgba = IntArray(pixels)
                if (buffer.white) {
                    for (index in 0 until pixels) rgba[index] = (coverage[index].toInt() shl 24) or 0xFFFFFF
                } else {
                    for (index in 0 until pixels) rgba[index] = (coverage[index].toInt() and 0xFF) * 0x01010101
                }
                output.data.duplicate().order(ByteOrder.LITTLE_ENDIAN).clear().asIntBuffer().put(rgba)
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
