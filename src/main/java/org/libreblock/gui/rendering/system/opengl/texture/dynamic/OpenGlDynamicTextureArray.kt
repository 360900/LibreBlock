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
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureArray
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.error.MemoryLeakException
import org.libreblock.gui.rendering.system.opengl.shader.OpenGlNativeShader
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL12.glTexImage3D
import org.lwjgl.opengl.GL12.glTexSubImage3D
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY
import java.nio.ByteBuffer

class OpenGlDynamicTextureArray(
    val system: OpenGlRenderSystem,
    val index: Int = system.textureUnits.allocate(),
    initialSize: Int = 32,
    resolution: Int,
    mipmaps: Int,
) : DynamicTextureArray(system.context, initialSize, mipmaps, resolution) {
    private val empty = IntArray(resolution * resolution) { 0x00 }
    private var handle = -1

    override fun upload(index: Int, texture: DynamicTexture) {
        if (Thread.currentThread() != context.thread) {
            context.queue += { upload(index, texture) }
            return
        }

        uploadOwned(index, texture) {
            system.activeTexture(this.index)
            if (system.boundTexture != handle) {
                gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
                system.boundTexture = handle
            }

            unsafeUpload(index, texture)
        }
    }

    private fun unsafeUpload(index: Int, texture: DynamicTexture) {
        val data = texture.data ?: throw IllegalArgumentException("No texture data?")
        if (data.size.x > resolution || data.size.y > resolution) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Dynamic texture is too big: $texture" }
        }

        for ((level, buffer) in levels(texture).withIndex()) {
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

    override fun upload() {
        if (handle >= 0) throw MemoryLeakException("Texture was not unloaded!")
        system.log { "Uploading dynamic textures" }
        val textures = this.textures
        val handle = OpenGlTextureUtil.createTextureArray(index, mipmaps)

        for (level in 0..mipmaps) {
            gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, level, GL_RGBA, resolution shr level, resolution shr level, textures.size, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        }

        val written = mutableListOf<Pair<Int, DynamicTexture>>()
        for ((index, textureReference) in textures.withIndex()) {
            val texture = textureReference?.get() ?: continue
            if (texture.data == null) continue
            unsafeUpload(index, texture)
            written += index to texture
        }
        this.handle = handle
        uploaded(textures.size, written)

        for (shader in shaders) {
            unsafeUse(shader)
        }
    }

    override fun unsafeUse(shader: TextureShader, name: String) {
        if (handle <= 0) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
        system.log { "Binding dynamic textures to $shader" }
        val native = shader.native.unsafeCast<OpenGlNativeShader>()
        shader.use()

        native.setTexture("$name[$index]", index)
    }

    override fun unload() {
        if (handle < 0) throw IllegalStateException("Not loaded!")
        system.activeTexture(index)
        gl { glDeleteTextures(handle) }
        this.handle = -1
        unloaded()
    }

    private fun createShaderIdentifier(array: Int = this.index, index: Int) = ShaderTextureIds.of(array, index)

    override fun createTexture(identifier: Any, index: Int): DynamicTexture {
        return OpenGlDynamicTexture(identifier, createShaderIdentifier(index = index))
    }
}
