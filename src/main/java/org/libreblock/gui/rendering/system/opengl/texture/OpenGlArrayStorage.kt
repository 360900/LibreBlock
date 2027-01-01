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

package org.libreblock.gui.rendering.system.opengl.texture

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.error.OpenGlError
import org.libreblock.gui.rendering.system.opengl.error.OpenGlException
import org.libreblock.gui.rendering.system.base.texture.array.ArrayGrowth
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL12.glTexImage3D
import org.lwjgl.opengl.GL30.*
import org.lwjgl.opengl.GL42.glTexStorage3D
import java.nio.ByteBuffer

/**
 * Allocates the texture arrays and copies the layers of one that grows.
 * [immutable] storage is preferred: NVIDIA keeps a texture of glTexImage3D in system memory at first and took 2 s to move 2048 filled layers out of it.
 */
open class OpenGlArrayStorage(
    private val system: OpenGlRenderSystem,
    private val immutable: Boolean = GL.getCapabilities().run { OpenGL42 || GL_ARB_texture_storage },
    private val copy: OpenGlLayerCopy = OpenGlLayerCopy(),
) {

    /** A new array of [layers] layers with [mipmaps] mipmap levels, bound to texture unit [unit]; null if the GPU refused it, no array is bound to the unit then */
    open fun allocate(unit: Int, mipmaps: Int, resolution: Int, layers: Int): Int? = allocate(unit, mipmaps, Vec2i(resolution), layers)

    fun allocate(unit: Int, mipmaps: Int, size: Vec2i, layers: Int): Int? {
        val handle = OpenGlTextureUtil.createTextureArray(unit, mipmaps)
        val error = refusal { gl { store(mipmaps, size, layers) } } ?: return handle
        delete(handle)
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not allocate a texture array of $layers layers of $size pixels (${layers * ArrayGrowth.bytes(size, mipmaps) / (1024 * 1024)} MiB): $error" }
        return null
    }

    private fun store(mipmaps: Int, size: Vec2i, layers: Int) {
        if (immutable) return glTexStorage3D(GL_TEXTURE_2D_ARRAY, mipmaps + 1, GL_RGBA8, size.x, size.y, layers)
        for (level in 0..mipmaps) {
            glTexImage3D(GL_TEXTURE_2D_ARRAY, level, GL_RGBA8, maxOf(size.x shr level, 1), maxOf(size.y shr level, 1), layers, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?)
        }
    }

    /** [allocate] on a thread with a shared context: Mesa clears the memory in the call, 60 ms for 560 MiB on an integrated GPU. Null if the GPU refused it */
    open fun reserve(mipmaps: Int, resolution: Int, layers: Int): Int? {
        val handle = glGenTextures()
        glBindTexture(GL_TEXTURE_2D_ARRAY, handle)
        OpenGlTextureUtil.sample(mipmaps)
        clearErrors()
        store(mipmaps, Vec2i(resolution), layers)
        val refused = glGetError() != GL_NO_ERROR
        glBindTexture(GL_TEXTURE_2D_ARRAY, 0)
        if (refused) glDeleteTextures(handle)
        glFinish() // the render thread sees it once this context is done with it
        return if (refused) null else handle
    }

    /** Copies [count] layers of [resolution] pixels from [start] on into [target], which has to be bound to the active texture unit; false if the GPU refused it */
    open fun copy(source: Int, target: Int, resolution: Int, mipmaps: Int, start: Int, count: Int) = copied(count) { copy.copy(source, target, resolution, mipmaps, start, count) }

    /** Copies the first [count] layers of [from] pixels into layers of [to] pixels of [target]; false if the GPU refused it */
    open fun scale(source: Int, target: Int, from: Int, to: Int, mipmaps: Int, count: Int) = copied(count) { copy.scale(source, target, from, to, mipmaps, count) }

    private fun copied(count: Int, copy: () -> Unit): Boolean {
        val error = refusal(copy) ?: return true
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not copy $count layers into a larger texture array: $error" }
        return false
    }

    fun delete(handle: Int) {
        gl { glDeleteTextures(handle) }
        if (system.boundTexture == handle) system.boundTexture = -1
    }

    companion object {

        /** The error of the OpenGL calls in [action], null if there is none */
        inline fun refusal(action: () -> Unit): OpenGlError? {
            clearErrors()
            try {
                action()
            } catch (error: OpenGlException) {
                return error.error
            }
            val error = glGetError()
            return if (error == GL_NO_ERROR) null else OpenGlError(error)
        }

        /** The errors of earlier calls are not those of the next one */
        fun clearErrors() {
            repeat(MAX_ERRORS) {
                val error = glGetError()
                if (error == GL_NO_ERROR) return
                Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Earlier OpenGL error: ${OpenGlError(error)}" }
            }
        }

        /** A lost context returns errors for ever */
        private const val MAX_ERRORS = 32
    }
}
