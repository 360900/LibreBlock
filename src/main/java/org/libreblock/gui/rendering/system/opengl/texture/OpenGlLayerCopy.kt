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

import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL12.glCopyTexSubImage3D
import org.lwjgl.opengl.GL30.*
import org.lwjgl.opengl.GL43.glCopyImageSubData

/** Copies layers between texture arrays on the GPU; without the copy function of OpenGL 4.3 through a framebuffer, never through system memory. */
class OpenGlLayerCopy(private val direct: Boolean = GL.getCapabilities().run { OpenGL43 || GL_ARB_copy_image }) {

    /** Copies [count] layers from [start] on, with all [levels] mipmap levels; [target] has to be bound to the active texture unit */
    fun copy(source: Int, target: Int, resolution: Int, levels: Int, start: Int, count: Int) {
        if (count <= 0) return
        if (direct) {
            for (level in 0..levels) {
                val size = maxOf(resolution shr level, 1)
                gl { glCopyImageSubData(source, GL_TEXTURE_2D_ARRAY, level, 0, 0, start, target, GL_TEXTURE_2D_ARRAY, level, 0, 0, start, size, size, count) }
            }
            return
        }
        framebuffer(GL_READ_FRAMEBUFFER, GL_READ_FRAMEBUFFER_BINDING) {
            for (level in 0..levels) {
                val size = maxOf(resolution shr level, 1)
                for (layer in start until start + count) {
                    gl { glFramebufferTextureLayer(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, source, level, layer) }
                    gl { glCopyTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, layer, 0, 0, size, size) }
                }
            }
        }
    }

    /** Copies the first [count] layers of [from] pixels into layers of [to] pixels, every texel becomes a square */
    fun scale(source: Int, target: Int, from: Int, to: Int, levels: Int, count: Int) {
        val scissor = gl { glIsEnabled(GL_SCISSOR_TEST) }
        if (scissor) gl { glDisable(GL_SCISSOR_TEST) }
        try {
            framebuffer(GL_READ_FRAMEBUFFER, GL_READ_FRAMEBUFFER_BINDING) {
                framebuffer(GL_DRAW_FRAMEBUFFER, GL_DRAW_FRAMEBUFFER_BINDING) {
                    for (level in 0..levels) blit(source, target, level, maxOf(from shr level, 1), maxOf(to shr level, 1), count)
                }
            }
        } finally {
            if (scissor) gl { glEnable(GL_SCISSOR_TEST) }
        }
    }

    private fun blit(source: Int, target: Int, level: Int, from: Int, to: Int, count: Int) {
        for (layer in 0 until count) {
            gl { glFramebufferTextureLayer(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, source, level, layer) }
            gl { glFramebufferTextureLayer(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, target, level, layer) }
            gl { glBlitFramebuffer(0, 0, from, from, 0, 0, to, to, GL_COLOR_BUFFER_BIT, GL_NEAREST) }
        }
    }

    private inline fun framebuffer(target: Int, binding: Int, use: () -> Unit) {
        val previous = gl { glGetInteger(binding) }
        val framebuffer = gl { glGenFramebuffers() }
        gl { glBindFramebuffer(target, framebuffer) }
        try {
            use()
        } finally {
            gl { glBindFramebuffer(target, previous) }
            gl { glDeleteFramebuffers(framebuffer) }
        }
    }
}
