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

package org.libreblock.gui.rendering.system.opengl.texture.dynamic

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureArray
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.error.MemoryLeakException
import org.libreblock.gui.rendering.system.opengl.shader.OpenGlNativeShader
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL12.glTexSubImage3D
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY

class OpenGlDynamicTextureArray(
    val system: OpenGlRenderSystem,
    val index: Int = system.textureUnits.allocate(),
    initialSize: Int = 32,
    resolution: Int,
    mipmaps: Int,
) : DynamicTextureArray(system.context, initialSize, mipmaps, resolution) {
    private var empty = IntArray(resolution * resolution)
    private var handle = -1

    override fun upload(index: Int, texture: DynamicTexture) {
        if (Thread.currentThread() != context.thread) {
            val resolution = resolution
            val images = texture.data?.let { Images(it, resolution, levels(texture, resolution)) } // filling and scaling takes milliseconds
            context.queue += { upload(index, texture, images) }
            return
        }
        upload(index, texture, null)
    }

    private fun upload(index: Int, texture: DynamicTexture, images: Images?) = uploadOwned(index, texture) { resolution ->
        system.activeTexture(this.index)
        if (system.boundTexture != handle) {
            gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
            system.boundTexture = handle
        }

        unsafeUpload(index, images?.takeIf { it.data === texture.data && it.resolution == resolution }?.levels ?: levels(texture, resolution), resolution)
    }

    /** The [levels] of [data] for layers of [resolution] pixels */
    private class Images(val data: TextureData, val resolution: Int, val levels: List<TextureBuffer>)

    override fun extend(layers: Int, resolution: Int): List<Pair<Int, DynamicTexture>>? {
        val (previous, size) = allocated
        val storage = system.arrayStorage
        val handle = storage.allocate(index, mipmaps, resolution, layers)
        if (handle == null) {
            bind(this.handle) // still drawn
            return null
        }
        val copied = when {
            resolution < size -> false
            resolution == size -> storage.copy(this.handle, handle, resolution, mipmaps, 0, previous)
            else -> storage.scale(this.handle, handle, size, resolution, mipmaps, previous)
        }
        val written = if (copied) emptyList() else try {
            fill(layers, resolution)
        } catch (error: Throwable) {
            glDeleteTextures(handle) // unchecked, only the first error counts
            bind(this.handle)
            throw error
        }
        storage.delete(this.handle)
        this.handle = handle
        system.layerRevisions.changed(index)
        return written
    }

    private fun bind(handle: Int) {
        system.activeTexture(index)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
        system.boundTexture = handle
    }

    /** Writes every texture of the first [layers] layers into the bound storage */
    private fun fill(layers: Int, resolution: Int): List<Pair<Int, DynamicTexture>> {
        val written = mutableListOf<Pair<Int, DynamicTexture>>()
        for ((index, reference) in textures.withIndex()) {
            if (index >= layers) break
            val texture = reference?.get() ?: continue
            if (texture.data == null) continue
            unsafeUpload(index, levels(texture, resolution), resolution)
            written += index to texture
        }
        return written
    }

    private fun unsafeUpload(index: Int, images: List<TextureBuffer>, resolution: Int) {
        system.layerRevisions.changed(this.index, index)
        if (empty.size != resolution * resolution) empty = IntArray(resolution * resolution)
        for ((level, buffer) in images.withIndex()) {
            val size = resolution shr level
            if (buffer.size.x != size || buffer.size.y != size) {
                // clear first
                gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, index, size, size, 1, GL_RGBA, GL_UNSIGNED_BYTE, empty) }
            }
            buffer.data.position(0)
            buffer.data.limit(buffer.data.capacity())
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, index, buffer.size.x, buffer.size.y, 1, buffer.glFormat, buffer.glType, buffer.data) }
        }
    }

    override fun upload(layers: Int, resolution: Int) {
        if (handle >= 0) throw MemoryLeakException("Texture was not unloaded!")
        system.log { "Uploading dynamic textures" }
        val handle = system.arrayStorage.allocate(index, mipmaps, resolution, layers) ?: return

        val written = try {
            fill(layers, resolution)
        } catch (error: Throwable) {
            glDeleteTextures(handle) // unchecked, only the first error counts
            system.boundTexture = -1
            throw error
        }
        this.handle = handle
        system.layerRevisions.changed(index)
        uploaded(layers, written, resolution)

        for (shader in shaders) {
            unsafeUse(shader)
        }
    }

    override fun unsafeUse(shader: TextureShader, name: String) {
        // a failed upload is tried again; the texture unit of the shader stays the same
        if (handle <= 0 && !failed) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
        system.log { "Binding dynamic textures to $shader" }
        val native = shader.native.unsafeCast<OpenGlNativeShader>()
        shader.use()

        native.setTexture("$name[$index]", index)
    }

    override fun unload() {
        if (handle < 0) throw IllegalStateException("Not loaded!")
        system.activeTexture(index)
        gl { glDeleteTextures(handle) }
        if (system.boundTexture == handle) system.boundTexture = -1
        this.handle = -1
        unloaded()
    }

    private fun createShaderIdentifier(array: Int = this.index, index: Int) = ShaderTextureIds.of(array, index)

    override fun createTexture(identifier: Any, index: Int): DynamicTexture {
        return OpenGlDynamicTexture(identifier, createShaderIdentifier(index = index))
    }
}
