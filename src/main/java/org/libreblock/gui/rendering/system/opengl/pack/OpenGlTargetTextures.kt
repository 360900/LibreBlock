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

package org.libreblock.gui.rendering.system.opengl.pack

import org.libreblock.gui.rendering.shader.pack.PackTarget
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.lwjgl.opengl.GL33.*
import java.nio.ByteBuffer
import java.util.EnumMap

/** Two-dimensional copies of the screen-sized targets, which are layers of texture arrays, made once a frame if a shader of a resource pack reads them. */
class OpenGlTargetTextures(private val system: OpenGlRenderSystem) {
    private class Copy(val texture: Int, val fbo: Int) {
        var width = 0
        var height = 0
        var frame = -1
    }

    private val copies = EnumMap<PackTarget.Kind, Copy>(PackTarget.Kind::class.java)

    /** The copy of [target], -1 if its unit has no array or one that can not be read; the active texture unit can change */
    operator fun get(target: PackTarget): Int {
        val copy = copies[target.kind] ?: create(target.kind).also { copies[target.kind] = it }
        if (copy.frame == target.frame) return copy.texture
        system.activeTexture(target.unit)
        val array = gl { glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY) }
        if (array <= 0) return -1
        if (!copy(copy, target.kind, array, gl { glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, 0, GL_TEXTURE_WIDTH) }, gl { glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, 0, GL_TEXTURE_HEIGHT) })) return -1
        copy.frame = target.frame
        return copy.texture
    }

    fun clear() {
        for (copy in copies.values) {
            gl { glDeleteTextures(copy.texture) }
            gl { glDeleteFramebuffers(copy.fbo) }
        }
        copies.clear()
        system.boundTexture = -1
    }

    private fun bind(texture: Int) {
        system.activeTexture(OpenGlLayerTextures.UNIT)
        gl { glBindTexture(GL_TEXTURE_2D, texture) }
        system.boundTexture = -1
    }

    private fun create(kind: PackTarget.Kind): Copy {
        val copy = Copy(gl { glGenTextures() }, gl { glGenFramebuffers() })
        bind(copy.texture)
        for (parameter in intArrayOf(GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER)) gl { glTexParameteri(GL_TEXTURE_2D, parameter, GL_NEAREST) }
        for (parameter in intArrayOf(GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T)) gl { glTexParameteri(GL_TEXTURE_2D, parameter, GL_CLAMP_TO_EDGE) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0) }
        if (kind == PackTarget.Kind.CLOUDS_DEPTH) depthOnly(copy.fbo)
        return copy
    }

    /** Without buffers for a colour, which OpenGL 3.3 needs for a framebuffer that has none */
    private fun depthOnly(fbo: Int) {
        val read = gl { glGetInteger(GL_READ_FRAMEBUFFER_BINDING) }
        val draw = gl { glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, fbo) }
        gl { glDrawBuffer(GL_NONE) }
        gl { glReadBuffer(GL_NONE) }
        gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, read) }
        gl { glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw) }
    }

    private fun copy(copy: Copy, kind: PackTarget.Kind, array: Int, width: Int, height: Int): Boolean {
        bind(copy.texture)
        if (copy.width != width || copy.height != height) {
            when (kind) {
                PackTarget.Kind.CLOUDS_DEPTH -> gl { glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT32F, width, height, 0, GL_DEPTH_COMPONENT, GL_FLOAT, null as ByteBuffer?) }
                PackTarget.Kind.WATER_MASK -> gl { glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, width, height, 0, GL_RED, GL_FLOAT, null as ByteBuffer?) }
                else -> gl { glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
            }
            copy.width = width
            copy.height = height
        }
        val previous = gl { glGetInteger(GL_READ_FRAMEBUFFER_BINDING) }
        gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, copy.fbo) }
        try {
            val depth = kind == PackTarget.Kind.CLOUDS_DEPTH
            gl { glFramebufferTextureLayer(GL_READ_FRAMEBUFFER, if (depth) GL_DEPTH_ATTACHMENT else GL_COLOR_ATTACHMENT0, array, 0, 0) }
            if (gl { glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) } != GL_FRAMEBUFFER_COMPLETE) return false
            gl { glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height) }
        } finally {
            gl { glFramebufferTexture2D(GL_READ_FRAMEBUFFER, if (kind == PackTarget.Kind.CLOUDS_DEPTH) GL_DEPTH_ATTACHMENT else GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0) } // a framebuffer keeps a deleted texture alive
            gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, previous) }
        }
        return true
    }
}
