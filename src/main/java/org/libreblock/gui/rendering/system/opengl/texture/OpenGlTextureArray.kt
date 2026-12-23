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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.cast
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.array.LayerBatch
import org.libreblock.gui.rendering.system.base.texture.array.ReadAhead
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout.Companion.RESOLUTIONS
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout.LayeredArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL11.glGetTexImage
import org.lwjgl.opengl.GL13.*
import org.lwjgl.opengl.GL30.GL_MAX_ARRAY_TEXTURE_LAYERS
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY
import org.lwjgl.opengl.GL42.glTexStorage3D
import org.lwjgl.opengl.GL43.glCopyImageSubData
import org.lwjgl.system.MemoryUtil
import java.nio.ByteBuffer

class OpenGlTextureArray(
    val system: OpenGlRenderSystem,
    async: Boolean,
    mipmaps: Int,
) : StaticTextureArray(system.context, async, mipmaps) {
    override val maxLayers get() = glGetInteger(GL_MAX_ARRAY_TEXTURE_LAYERS).coerceIn(1, ShaderTextureIds.MAX_LAYERS)
    private val handles: MutableMap<LayeredArray, Int> = mutableMapOf()
    private val allocated: MutableMap<LayeredArray, Int> = mutableMapOf()

    private val resolution = Array<MutableList<Texture>>(RESOLUTIONS.size) { mutableListOf() }
    private var placing = false
    private val storage by lazy { GL.getCapabilities().run { (OpenGL42 || GL_ARB_texture_storage) && (OpenGL43 || GL_ARB_copy_image) } }
    private val unfilled: MutableList<Pair<LayeredArray, Texture>> = mutableListOf()


    override fun checkReady() {
        if (state != TextureArrayStates.UPLOADED) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
    }

    override fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int) {
        shader.native.setTexture("$name[$index]", textureUnit)
    }

    override fun findResolution(size: Vec2i): Vec2i {
        if (size.x >= maxResolution || size.y >= maxResolution) return Vec2i(maxResolution)
        val resolution = TextureArrayLayout.resolution(size)
        if (resolution < 0) return Vec2i(0, 0)
        return Vec2i(resolution)
    }

    private fun glUpload(texture: Texture, images: List<TextureBuffer>) {
        val data = texture.renderData.cast<OpenGlTextureData>()

        for ((level, buffer) in images.withIndex()) {
            buffer.data.position(0)
            buffer.data.limit(buffer.data.capacity())
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, data.index, buffer.size.x, buffer.size.y, 1, buffer.glFormat, buffer.glType, buffer.data) }
        }
    }

    private fun bind(array: LayeredArray) {
        val handle = handles[array] ?: error("Texture array ${array.unit} is not uploaded!")
        system.activeTexture(array.unit)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
        system.boundTexture = handle
    }

    private fun resize(array: LayeredArray) {
        val previous = allocated[array] ?: 0
        if (previous >= array.layers) return
        val resolution = array.resolution
        val mipmaps = levels(array)
        system.log { "Allocating ${array.layers} layers of ${resolution}x${resolution} static textures" }
        if (storage) store(array, previous, mipmaps) else allocate(array, previous, mipmaps)
        allocated[array] = array.layers
    }

    /** A new texture on the GPU, with the [previous] layers copied there. NVIDIA keeps a texture of [allocate] in system memory at first and took 2 s to move 2048 filled layers. */
    private fun store(array: LayeredArray, previous: Int, mipmaps: Int) {
        val old = handles[array]
        val handle = OpenGlTextureUtil.createTextureArray(array.unit, mipmaps)
        handles[array] = handle
        gl { glTexStorage3D(GL_TEXTURE_2D_ARRAY, mipmaps + 1, GL_RGBA8, array.resolution, array.resolution, array.layers) }
        if (old == null) return
        if (previous > 0) for (level in 0..mipmaps) {
            val size = array.resolution shr level
            gl { glCopyImageSubData(old, GL_TEXTURE_2D_ARRAY, level, 0, 0, 0, handle, GL_TEXTURE_2D_ARRAY, level, 0, 0, 0, size, size, previous) }
        }
        gl { glDeleteTextures(old) }
    }

    private fun allocate(array: LayeredArray, previous: Int, mipmaps: Int) {
        val resolution = array.resolution
        if (array !in handles) handles[array] = OpenGlTextureUtil.createTextureArray(array.unit, mipmaps) else bind(array)

        val copies = if (previous == 0) emptyList() else (0..mipmaps).map { level ->
            val size = resolution shr level
            MemoryUtil.memAlloc(size * size * 4 * previous).also { gl { glGetTexImage(GL_TEXTURE_2D_ARRAY, level, GL_RGBA, GL_UNSIGNED_BYTE, it) } }
        }
        for (level in 0..mipmaps) {
            val size = resolution shr level
            gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, level, GL_RGBA8, size, size, array.layers, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        }
        for ((level, copy) in copies.withIndex()) {
            val size = resolution shr level
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, 0, size, size, previous, GL_RGBA, GL_UNSIGNED_BYTE, copy) }
            MemoryUtil.memFree(copy)
        }
    }

    override fun update(texture: Texture) {
        val data = texture.renderData.cast<OpenGlTextureData>()
        val array = layout[texture]?.array ?: error("Texture array ${data.array} is not uploaded!")
        bind(array)
        glUpload(texture, images(texture, array))
    }


    override fun upload(textures: Collection<Texture>) {
        if (state != TextureArrayStates.LOADED && state != TextureArrayStates.UPLOADED) throw IllegalStateException("Not loaded!")

        for (texture in textures) {
            this.resolution[RESOLUTIONS.indexOf(TextureArrayLayout.resolution(texture.size))] += texture
        }
    }

    override fun upload(latch: AbstractLatch?) {
        val first = state == TextureArrayStates.LOADED
        super.upload(latch)
        var total = 0
        for ((index, textures) in resolution.withIndex()) {
            if (textures.isEmpty()) continue
            val resolution = RESOLUTIONS[index]
            val slots = layout.add(resolution, textures, maxLayers)
            textures.clear()

            uploadSlots(slots)
            total += slots.size
        }

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Loaded ${named.size} textures containing ${animator.size} animated ones, uploaded $total into ${layout.size} arrays!" }

        if (first) {
            animator.init()
        }
        refreshShaders()
    }

    private fun uploadSlots(slots: List<TextureArrayLayout.Slot>) {
        for ((array, added) in slots.groupBy { it.array }) {
            resize(array)
            bind(array)
            for (slot in added) {
                val texture = slot.texture
                texture.renderData = OpenGlTextureData.of(slot)
                if (placing) unfilled += array to texture
            }
            if (!placing) for (upload in uploads(added)) upload()
        }
    }

    /** [images] were put together earlier: the frame of an animated texture can have changed since */
    private fun fill(texture: Texture, array: LayeredArray, images: List<TextureBuffer>) {
        glUpload(texture, if (texture.animation == null) images else images(texture, array))
        filled(texture)
    }

    private fun filled(texture: Texture) {
        if (texture.animation == null) {
            texture.data = TextureData.NULL
        }
    }

    private fun fill(batch: LayerBatch, pixels: List<ByteBuffer>) {
        for ((level, data) in pixels.withIndex()) {
            val size = batch.array.resolution shr level
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, batch.layer, size, size, batch.textures.size, GL_RGBA, GL_UNSIGNED_BYTE, data) }
        }
        for (texture in batch.textures) {
            // its frame can have changed since the pixels were put together
            if (texture.animation != null) glUpload(texture, images(texture, batch.array))
            filled(texture)
        }
    }

    override fun place(latch: AbstractLatch?) {
        placing = true
        try {
            upload(latch)
        } finally {
            placing = false
        }
    }

    override fun uploads(): List<() -> Unit> {
        val slots = unfilled.mapNotNull { (_, texture) -> layout[texture] }
        unfilled.clear()
        return uploads(slots)
    }

    /** The pixels are put together on other threads ahead of the upload, [AHEAD_BYTES] of them at once; a single texture needs no copy and uploads its images */
    private fun uploads(slots: List<TextureArrayLayout.Slot>): List<() -> Unit> {
        val batches = LayerBatch.of(slots) { it.texture.data.collect().take(levels(it.array) + 1) }
        val ahead = ReadAhead(batches.map { it.bytes(levels(it.array)) }, AHEAD_BYTES) { prepare(batches[it]) }
        return batches.map { batch ->
            {
                val upload = ahead.take()
                bind(batch.array)
                upload()
            }
        }
    }

    /** Puts the pixels of [batch] together and returns their upload */
    private fun prepare(batch: LayerBatch): () -> Unit {
        val single = batch.textures.singleOrNull()
        if (single != null) {
            val images = images(single, batch.array)
            return { fill(single, batch.array, images) }
        }
        val pixels = batch.pixels { images(it, batch.array) }
        return {
            if (pixels != null) fill(batch, pixels) else for (texture in batch.textures) fill(texture, batch.array, images(texture, batch.array))
        }
    }

    override fun reupload(slots: List<TextureArrayLayout.Slot>) {
        for (handle in handles.values) gl { glDeleteTextures(handle) }
        handles.clear()
        allocated.clear()
        system.boundTexture = -1
        uploadSlots(slots)
    }

    override fun unload(textures: Collection<Texture>) {
        val unloaded = textures.toSet()
        unfilled.removeAll { it.second in unloaded }
        for (array in layout.remove(textures)) {
            val handle = handles.remove(array) ?: continue
            allocated -= array
            gl { glDeleteTextures(handle) }
            if (system.boundTexture == handle) {
                system.boundTexture = -1
            }
        }
        for (queued in resolution) {
            queued.clear()
        }
    }

    private companion object {
        const val AHEAD_BYTES = 48L shl 20
    }
}
