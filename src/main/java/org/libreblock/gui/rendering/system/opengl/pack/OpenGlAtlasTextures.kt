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

import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.lwjgl.opengl.GL33.*
import java.nio.ByteBuffer

/** The atlases that shaders of resource packs draw with, put together from the layers of their sprites; a sprite is copied again once its layer changed. */
class OpenGlAtlasTextures(private val system: OpenGlRenderSystem) {
    private class Part(val texture: Texture) {
        var revision = -1L
    }

    private class Atlas(val handle: Int, val width: Int, val height: Int, val levels: Int, val registry: Any, val revision: Int, val parts: List<Part>) {
        var changes = -1
    }

    private val atlases = HashMap<TextureAtlasType, Atlas>()
    private var fbo = -1
    private var vao = -1
    private var buffer = -1
    private var program = -1
    private var texture = -1
    private var level = -1
    private var size = -1

    /** The texture of [type], -1 if there is no such atlas or it can not be drawn into; the active texture unit can change */
    operator fun get(type: TextureAtlasType): Int {
        val textures = system.context.textures
        val registry = textures.atlases ?: return -1
        var atlas = atlases[type]
        if (atlas == null || atlas.registry !== registry || atlas.revision != textures.static.revision) {
            atlas?.let { gl { glDeleteTextures(it.handle) } }
            atlases -= type
            atlas = create(type) ?: return -1
            atlases[type] = atlas
        }
        val changes = system.layerRevisions.count
        if (atlas.changes != changes) {
            if (!update(atlas)) return -1
            atlas.changes = changes
        }
        return atlas.handle
    }

    fun clear() {
        for (atlas in atlases.values) gl { glDeleteTextures(atlas.handle) }
        atlases.clear()
        system.boundTexture = -1
        if (program < 0) return
        system.programs.release(program)
        gl { glDeleteProgram(program) }
        gl { glDeleteFramebuffers(fbo) }
        gl { glDeleteVertexArrays(vao) }
        gl { glDeleteBuffers(buffer) }
        if (system.boundVao == vao) system.boundVao = -1
        system.boundBuffer -= GL_ARRAY_BUFFER
        program = -1
    }

    private fun bind(handle: Int) {
        system.activeTexture(OpenGlLayerTextures.UNIT)
        gl { glBindTexture(GL_TEXTURE_2D, handle) }
        system.boundTexture = -1
    }

    private fun create(type: TextureAtlasType): Atlas? {
        val static = system.context.textures.static
        val registry = system.context.textures.atlases!!
        val built = registry[type] ?: return null
        val levels = minOf(built.mipLevel, static.mipmaps)
        val handle = gl { glGenTextures() }
        bind(handle)
        for (level in 0..levels) gl { glTexImage2D(GL_TEXTURE_2D, level, GL_RGBA8, maxOf(built.width shr level, 1), maxOf(built.height shr level, 1), 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, if (levels == 0) GL_NEAREST else GL_NEAREST_MIPMAP_NEAREST) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, levels) }
        return Atlas(handle, built.width, built.height, levels, registry, static.revision, static.uploaded().filter { it.uploaded && it.atlas == type && it.sprite != null }.map { Part(it) })
    }

    private fun update(atlas: Atlas): Boolean {
        val changed = atlas.parts.filter { it.revision != revision(it) }
        if (changed.isEmpty()) return true
        val capabilities = STATE.filter { capability -> gl { glIsEnabled(capability) } }
        val framebuffer = gl { glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) }
        val polygonMode = system.polygonMode
        val shader = system.shader.shader
        system.shader.shader = null
        if (program < 0) create()
        val mask = writeAll()
        try {
            gl { glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo) }
            for (capability in capabilities) gl { glDisable(capability) }
            system.polygonMode = PolygonModes.FILL
            gl { glUseProgram(program) }
            gl { glBindVertexArray(vao) }
            system.boundVao = vao
            for ((unit, parts) in changed.groupBy { ShaderTextureIds.array(it.texture.shaderId) }) {
                if (!draw(atlas, unit, parts)) return false
                for (part in parts) part.revision = revision(part)
            }
            return true
        } finally {
            gl { glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0) }
            gl { glUseProgram(0) }
            shader.again()
            gl { glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer) }
            system.viewport.let { gl { glViewport(0, 0, it.x, it.y) } }
            system.polygonMode = polygonMode
            for (capability in capabilities) gl { glEnable(capability) }
            writeOnly(mask)
        }
    }

    private fun create() {
        program = system.programs.link(ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, VERTEX), ProgramSource.Stage(GL_FRAGMENT_SHADER, FRAGMENT))), listOf("atlas.vsh", "atlas.fsh"), "atlas")
        texture = gl { glGetUniformLocation(program, "uTexture") }
        level = gl { glGetUniformLocation(program, "uLevel") }
        size = gl { glGetUniformLocation(program, "uSize") }
        fbo = gl { glGenFramebuffers() }
        vao = gl { glGenVertexArrays() }
        buffer = gl { glGenBuffers() }
        gl { glBindVertexArray(vao) }
        system.boundVao = vao
        system.bindBuffer(GL_ARRAY_BUFFER, buffer)
        for ((location, components, offset) in listOf(Triple(0, 4, 0L), Triple(1, 2, 16L))) {
            gl { glVertexAttribIPointer(location, components, GL_INT, PART_INTS * Int.SIZE_BYTES, offset) }
            gl { glVertexAttribDivisor(location, 1) }
            gl { glEnableVertexAttribArray(location) }
        }
    }

    /** Draws the sprites of [parts] with their borders, which repeat the texels next to them, into every level */
    private fun draw(atlas: Atlas, unit: Int, parts: List<Part>): Boolean {
        val data = IntArray(parts.size * PART_INTS)
        for ((index, part) in parts.withIndex()) {
            val sprite = part.texture.sprite!!
            val values = intArrayOf(sprite.x + sprite.padding, sprite.y + sprite.padding, sprite.width, sprite.height, sprite.padding, ShaderTextureIds.layer(part.texture.shaderId))
            values.copyInto(data, index * PART_INTS)
        }
        system.bindBuffer(GL_ARRAY_BUFFER, buffer)
        gl { glBufferData(GL_ARRAY_BUFFER, data, GL_STREAM_DRAW) }
        gl { glUniform1i(texture, unit) }
        for (level in 0..atlas.levels) {
            gl { glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, atlas.handle, level) }
            if (gl { glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) } != GL_FRAMEBUFFER_COMPLETE) return false
            val width = maxOf(atlas.width shr level, 1)
            val height = maxOf(atlas.height shr level, 1)
            gl { glViewport(0, 0, width, height) }
            gl { glUniform1i(this.level, level) }
            gl { glUniform2i(size, width, height) }
            gl { glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, parts.size) }
        }
        return true
    }

    private fun revision(part: Part) = part.texture.shaderId.let { system.layerRevisions[ShaderTextureIds.array(it), ShaderTextureIds.layer(it)] }

    private companion object {
        const val PART_INTS = 6
        val STATE = intArrayOf(GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST)

        /** One instance for each sprite: its place in the atlas and its size, then its border and its layer */
        const val VERTEX = """#version 330 core
layout (location = 0) in ivec4 vinRect;
layout (location = 1) in ivec2 vinSource;

uniform int uLevel;
uniform ivec2 uSize;

flat out ivec4 finRect;
flat out int finLayer;

void main() {
    finRect = ivec4(vinRect.xy >> uLevel, max(vinRect.zw >> uLevel, ivec2(1)));
    finLayer = vinSource.y;
    int border = vinSource.x >> uLevel;
    vec2 pixel = vec2(finRect.xy - border) + vec2(gl_VertexID & 1, gl_VertexID >> 1) * vec2(finRect.zw + 2 * border);
    gl_Position = vec4(pixel / vec2(uSize) * 2.0 - 1.0, 0.0, 1.0);
}
"""
        const val FRAGMENT = """#version 330 core
flat in ivec4 finRect;
flat in int finLayer;

uniform sampler2DArray uTexture;
uniform int uLevel;

out vec4 foutColor;

void main() {
    ivec2 texel = clamp(ivec2(gl_FragCoord.xy) - finRect.xy, ivec2(0), finRect.zw - 1);
    foutColor = texelFetch(uTexture, ivec3(texel, finLayer), uLevel);
}
"""
    }
}
