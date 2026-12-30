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

import org.libreblock.gui.rendering.shader.pack.PackTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.lwjgl.opengl.GL33.*
import kotlin.math.roundToInt

/** Two-dimensional copies of the texture array layers that shaders of resource packs draw with, made again once their layer changed. */
class OpenGlLayerTextures(private val system: OpenGlRenderSystem) {
    private class Copy(val handle: Int) {
        var width = 0
        var height = 0
        var revision = -1L
    }

    /** Least recently used first */
    private val copies = LinkedHashMap<PackTexture, Copy>(16, 0.75f, true)
    private var fbo = -1

    /** The copy for [texture], -1 if there is no such array or it can not be read; the active texture unit can change */
    operator fun get(texture: PackTexture): Int {
        val key = texture.copy(id = texture.id and KEY)
        val unit = ShaderTextureIds.array(key.id)
        val layer = ShaderTextureIds.layer(key.id)
        val revision = system.layerRevisions[unit, layer]
        val copy = copies[key] ?: create(key).also { copies[key] = it; evict() }
        if (copy.revision != revision) {
            if (!copy(copy, key, unit, layer)) return -1
            copy.revision = revision
        }
        return copy.handle
    }

    private fun create(texture: PackTexture): Copy {
        val handle = gl { glGenTextures() }
        bind(handle)
        val filter = if (texture.id and ShaderTextureIds.LINEAR != 0) GL_LINEAR else GL_NEAREST
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter) }
        val wrap = if (texture.repeat) GL_REPEAT else GL_CLAMP_TO_EDGE
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0) }
        if (texture.intensity) gl { glTexParameteriv(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_RGBA, intArrayOf(GL_RED, GL_ZERO, GL_ZERO, GL_ONE)) }
        return Copy(handle)
    }

    private fun bind(handle: Int) {
        system.activeTexture(UNIT)
        gl { glBindTexture(GL_TEXTURE_2D, handle) }
        system.boundTexture = -1
    }

    private fun copy(copy: Copy, texture: PackTexture, unit: Int, layer: Int): Boolean {
        system.activeTexture(unit)
        val array = gl { glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY) }
        if (array <= 0) return false
        val size = gl { glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, 0, GL_TEXTURE_WIDTH) }
        if (size <= 0 || layer >= gl { glGetTexLevelParameteri(GL_TEXTURE_2D_ARRAY, 0, GL_TEXTURE_DEPTH) }) return false
        if (fbo < 0) fbo = gl { glGenFramebuffers() }
        val previous = gl { glGetInteger(GL_READ_FRAMEBUFFER_BINDING) }
        gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, fbo) }
        try {
            gl { glFramebufferTextureLayer(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, array, 0, layer) }
            if (gl { glCheckFramebufferStatus(GL_READ_FRAMEBUFFER) } != GL_FRAMEBUFFER_COMPLETE) return false
            bind(copy.handle)
            val width = (size * texture.width).roundToInt().coerceIn(1, size)
            val height = (size * texture.height).roundToInt().coerceIn(1, size)
            if (copy.width != width || copy.height != height) {
                gl { glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 0, 0, width, height, 0) }
                copy.width = width
                copy.height = height
            } else {
                gl { glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height) }
            }
        } finally {
            gl { glFramebufferTexture2D(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0) }
            gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, previous) }
        }
        return true
    }

    private fun evict() {
        if (copies.size <= MAX_COPIES) return
        val oldest = copies.entries.iterator().run { next().also { remove() } }
        gl { glDeleteTextures(oldest.value.handle) }
    }

    fun clear() {
        for (copy in copies.values) gl { glDeleteTextures(copy.handle) }
        copies.clear()
        if (fbo >= 0) gl { glDeleteFramebuffers(fbo) }
        fbo = -1
        system.boundTexture = -1
    }

    companion object {
        /** The texture unit whose two-dimensional target the copies use, as framebuffers do */
        const val UNIT = 0
        private const val MAX_COPIES = 256
        private const val KEY = (-1 shl ShaderTextureIds.ARRAY_SHIFT) or (ShaderTextureIds.LAYER_MASK shl ShaderTextureIds.LAYER_SHIFT) or ShaderTextureIds.LINEAR
    }
}
