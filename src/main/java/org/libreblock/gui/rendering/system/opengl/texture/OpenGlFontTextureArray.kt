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

package org.libreblock.gui.rendering.system.opengl.texture

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.array.font.FontCompressions
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray.Companion.rgba
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL30.*
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture

class OpenGlFontTextureArray(
    val system: OpenGlRenderSystem,
    compressed: FontCompressions,
) : FontTextureArray(system.context, RESOLUTION, compressed) {
    override val index = system.textureUnits.allocate()
    private var handle = -1
    private var size = GlyphAtlas.MAX_GLYPH_SIZE
    private var layers = 0
    private var used = 0

    override val pageSize get() = size

    // pages added later hold glyphs of up to the largest glyph size
    private fun resolution(pages: List<Texture>) = Integer.highestOneBit(maxOf(GlyphAtlas.MAX_GLYPH_SIZE, pages.maxOfOrNull { maxOf(it.size.x, it.size.y) } ?: 1) * 2 - 1).coerceAtMost(RESOLUTION)

    /** Assigns every page its layer, so the glyphs can transform their uvs before [upload] */
    override fun prepare(pages: List<Texture>) {
        super.prepare(pages)
        // layers only need to be as large as the largest font texture
        val resolution = resolution(pages)
        for ((layer, page) in pages.withIndex()) {
            val size = page.size
            page.renderData = OpenGlTextureData(index, layer, if (size.x == resolution && size.y == resolution) null else Vec2f(size) / resolution)
        }
    }

    /** [page] as an RGBA layer, at least [resolution] high: sub-images shorter than the layer are rejected by some drivers */
    private fun layer(page: Texture, resolution: Int): TextureBuffer {
        val rgba = rgba(page.data.buffer)
        if (rgba.size.y >= resolution) return rgba.apply { data.clear() }
        return rgba.create(Vec2i(rgba.size.x, resolution)).also { it.data.put(0, rgba.data, 0, rgba.size.x * rgba.size.y * 4) }
    }

    override fun upload(pages: List<Texture>) {
        val resolution = resolution(pages)
        val handle = OpenGlTextureUtil.createTextureArray(index, 0)
        // the layers are converted off the render thread, a few ahead of the upload, so only those are held at once
        val converted = ArrayDeque<CompletableFuture<TextureBuffer>>()
        var next = 0
        fun convert() {
            if (next >= pages.size) return
            val page = pages[next++]
            converted += CompletableFuture.supplyAsync { layer(page, resolution) }
        }
        try {
            gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, resolution, resolution, pages.size, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
            repeat(CONVERTING) { convert() }
            for ((layer, page) in pages.withIndex()) {
                val upload = converted.removeFirst().join()
                convert()
                gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer, upload.size.x, upload.size.y, 1, upload.glFormat, upload.glType, upload.data) }
                page.data = TextureData.NULL // fonts are built again on reload, the layer is all that is needed
            }
        } catch (error: Throwable) {
            for (future in converted) future.cancel(false)
            gl { glDeleteTextures(handle) }
            system.activeTexture(index)
            if (this.handle >= 0) gl { glBindTexture(GL_TEXTURE_2D_ARRAY, this.handle) }
            system.boundTexture = this.handle
            throw error
        }
        if (this.handle >= 0) gl { glDeleteTextures(this.handle) }
        this.handle = handle
        this.size = resolution
        this.layers = pages.size
        this.used = pages.size

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Loaded ${pages.size} font textures" }
    }

    override fun assign(page: Texture, layer: Int) {
        page.renderData = OpenGlTextureData(index, layer, null)
    }

    private fun bind() {
        system.activeTexture(index)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
        system.boundTexture = handle
    }

    /** Moves the layers into a new array of [capacity] layers on the GPU */
    private fun grow(capacity: Int) {
        val previous = handle
        val handle = OpenGlTextureUtil.createTextureArray(index, 0)
        gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, size, size, capacity, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        val read = gl { glGetInteger(GL_READ_FRAMEBUFFER_BINDING) }
        val framebuffer = gl { glGenFramebuffers() }
        gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer) }
        for (layer in 0 until used) {
            gl { glFramebufferTextureLayer(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, previous, 0, layer) }
            gl { glCopyTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer, 0, 0, size, size) }
        }
        gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, read) }
        gl { glDeleteFramebuffers(framebuffer) }
        gl { glDeleteTextures(previous) }
        this.handle = handle
        this.layers = capacity
    }

    override fun add(layer: Int) {
        if (handle < 0) return
        if (layer >= layers) grow(maxOf(layer + 1, layers + maxOf(GROW, layers / 4)))
        bind()
        val empty = RGBA8Buffer(Vec2i(size))
        gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer, size, size, 1, GL_RGBA, GL_UNSIGNED_BYTE, empty.data) }
        used = maxOf(used, layer + 1)
    }

    override fun write(layer: Int, x: Int, y: Int, glyph: TextureBuffer) {
        if (handle < 0 || layer >= used) return
        bind()
        val rgba = rgba(glyph)
        gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, x, y, layer, rgba.size.x, rgba.size.y, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba.data) }
    }

    override fun use(shader: TextureShader, name: String) {
        if (state != TextureArrayStates.UPLOADED) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
        shader.use()

        shader.native.setTexture("$name[$index]", index)
    }


    override fun load(latch: AbstractLatch?) {
        if (state != TextureArrayStates.PREPARING) throw IllegalStateException("Already loaded!")
        state = TextureArrayStates.LOADED
    }

    private companion object {
        const val RESOLUTION = 1024
        const val CONVERTING = 4
        const val GROW = 4
    }
}
