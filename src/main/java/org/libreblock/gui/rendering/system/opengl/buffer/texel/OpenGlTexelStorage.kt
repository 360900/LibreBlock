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

package org.libreblock.gui.rendering.system.opengl.buffer.texel

import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlArrayStorage
import org.lwjgl.opengl.GL11.GL_NO_ERROR
import org.lwjgl.opengl.GL11.glFinish
import org.lwjgl.opengl.GL11.glGetError
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL15.GL_STATIC_DRAW
import org.lwjgl.opengl.GL15.glBindBuffer
import org.lwjgl.opengl.GL15.glBufferData
import org.lwjgl.opengl.GL15.glIsBuffer
import org.lwjgl.opengl.GL31.GL_COPY_WRITE_BUFFER
import org.lwjgl.opengl.GL31.GL_MAX_TEXTURE_BUFFER_SIZE

/** The buffers of [OpenGlTexelArena] */
open class OpenGlTexelStorage(private val system: OpenGlRenderSystem) {

    /** A buffer whose memory may not be there yet */
    interface Pending {
        val done: Boolean

        /** The buffer once [done], null if the GPU refused it */
        fun take(): Int?
    }

    /** The texels of the largest buffer texture */
    open fun limit() = gl { glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE) }.let { if (it <= 0) Int.MAX_VALUE else it }.coerceAtMost(Int.MAX_VALUE / TexelBuffer.BYTES)

    /** Runs [create] on a thread with a shared context, null if there is none */
    protected open fun start(create: () -> Int?) = system.programs.start(create)

    /** A buffer of [bytes], null if the GPU refused it */
    open fun create(bytes: Long): Int? {
        val buffer = name()
        val made = gl { allocate(buffer, bytes) }
        if (!made) OpenGlTexelPage.delete(system, buffer)
        return if (made) buffer else null
    }

    /**
     * Starts a buffer of [bytes]: on a thread with a shared context if the driver has one, else at once. If the thread ends before, [Pending.take] makes it.
     * The buffer itself is made here: Mesa frees one that was made in another context only once that context makes the next.
     */
    open fun prepare(bytes: Long): Pending {
        val buffer = name()
        gl { glIsBuffer(buffer) } // a threaded driver has bound it once this returns
        val job = start { if (allocate(buffer, bytes)) buffer.also { glFinish() } else null }
        val made = job == null && gl { allocate(buffer, bytes) }
        return object : Pending {
            override val done get() = job?.done ?: true
            override fun take(): Int? {
                val made = when {
                    job == null -> made
                    job.started -> job.program != null
                    else -> gl { allocate(buffer, bytes) }
                }
                if (made) return buffer
                OpenGlTexelPage.delete(system, buffer)
                return null
            }
        }
    }

    private fun name(): Int {
        val buffer = system.bufferNames.next()
        gl { glBindBuffer(GL_COPY_WRITE_BUFFER, buffer) }
        return buffer
    }

    private fun allocate(buffer: Int, bytes: Long): Boolean {
        OpenGlArrayStorage.clearErrors()
        glBindBuffer(GL_COPY_WRITE_BUFFER, buffer)
        glBufferData(GL_COPY_WRITE_BUFFER, bytes, USAGE)
        val made = glGetError() == GL_NO_ERROR
        glBindBuffer(GL_COPY_WRITE_BUFFER, 0)
        return made
    }

    companion object {
        /** NVIDIA keeps dynamic buffers in system memory: the first upload after growing waits until the copy came back (1 ms per MiB) */
        const val USAGE = GL_STATIC_DRAW
    }
}
