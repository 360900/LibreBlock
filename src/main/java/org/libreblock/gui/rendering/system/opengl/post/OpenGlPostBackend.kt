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

package org.libreblock.gui.rendering.system.opengl.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.post.*
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlFramebuffer
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.texture.OpenGlTextureAttachment
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*
import java.nio.ByteBuffer

class OpenGlPostBackend(private val system: OpenGlRenderSystem) : PostBackend {
    private val assets get() = system.context.environment.assets
    private var vao = -1
    private var nearest = -1
    private var linear = -1
    private var units = 0
    private val bindings = ArrayList<Int>()
    private val buffers = ArrayList<Int>()
    private var scratch: ByteBuffer = BufferUtils.createByteBuffer(256)

    private fun init() {
        if (vao >= 0) return
        vao = gl { glGenVertexArrays() }
        nearest = sampler(GL_NEAREST)
        linear = sampler(GL_LINEAR)
    }

    private fun sampler(filter: Int): Int {
        val sampler = gl { glGenSamplers() }
        gl { glSamplerParameteri(sampler, GL_TEXTURE_MIN_FILTER, filter) }
        gl { glSamplerParameteri(sampler, GL_TEXTURE_MAG_FILTER, filter) }
        gl { glSamplerParameteri(sampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE) }
        gl { glSamplerParameteri(sampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE) }
        return sampler
    }

    /**
     * Post samplers use the 2D target of the first texture units, the other renderers only keep texture arrays there.
     */
    private fun unit(index: Int): Int {
        if (index >= OpenGlRenderSystem.MAX_TEXTURE_UNITS) throw PostShaderException("Too many post samplers")
        units = maxOf(units, index + 1)
        return index
    }

    private fun binding(index: Int): Int {
        while (bindings.size <= index) {
            bindings += system.nextUniformBufferIndex++
            buffers += gl { glGenBuffers() }
        }
        return bindings[index]
    }

    private fun texture(size: Vec2i, internal: Int, format: Int, type: Int, data: ByteBuffer? = null): Int {
        val texture = gl { glGenTextures() }
        gl { glActiveTexture(GL_TEXTURE0 + unit(0)) }
        gl { glBindTexture(GL_TEXTURE_2D, texture) }
        gl { glTexImage2D(GL_TEXTURE_2D, 0, internal, size.x, size.y, 0, format, type, data) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0) }
        return texture
    }

    override fun createTarget(size: Vec2i, depth: Boolean): PostRenderTarget {
        init()
        val color = texture(size, GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE)
        val depthTexture = if (depth) texture(size, GL_DEPTH_COMPONENT32F, GL_DEPTH_COMPONENT, GL_FLOAT) else -1
        val fbo = gl { glGenFramebuffers() }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, fbo) }
        gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0) }
        val status = gl { glCheckFramebufferStatus(GL_FRAMEBUFFER) }
        restore()
        check(status == GL_FRAMEBUFFER_COMPLETE) { "Post target is incomplete: $status" }
        return Target(size, color, depthTexture, fbo)
    }

    fun main(framebuffer: Framebuffer): PostRenderTarget = Main(framebuffer as OpenGlFramebuffer)

    fun bind(target: PostRenderTarget) = (target as GlTarget).bindOutput()

    fun alpha(write: Boolean) = gl { glColorMask(true, true, true, write) }

    /**
     * Copies colour from [source] (the default framebuffer when null) of [size] into [target].
     */
    fun copy(source: PostRenderTarget?, target: PostRenderTarget, size: Vec2i) {
        bind(target)
        gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, (source as Target?)?.fbo ?: 0) }
        gl { glBlitFramebuffer(0, 0, size.x, size.y, 0, 0, target.size.x, target.size.y, GL_COLOR_BUFFER_BIT, GL_NEAREST) }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, 0) }
    }

    override fun clear(target: PostRenderTarget, color: FloatArray) {
        target as GlTarget
        target.bindOutput()
        gl { glDisable(GL_SCISSOR_TEST) }
        gl { glClearColor(color[0], color[1], color[2], color[3]) }
        gl { glClear(GL_COLOR_BUFFER_BIT) }
        val clear = system.clearColor
        gl { glClearColor(clear.redf, clear.greenf, clear.bluef, clear.alphaf) }
        if (target is Target && target.depthTexture >= 0) {
            system.depthMask = true
            gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, target.depthTexture, 0) }
            gl { glClearDepth(0.0) }
            gl { glClear(GL_DEPTH_BUFFER_BIT) }
            gl { glClearDepth(1.0) }
            gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, 0, 0) }
        }
    }

    override fun loadTexture(location: ResourceLocation): PostSampled {
        init()
        val buffer = assets[location].readTexture(RGBA8Buffer)
        val data = BufferUtils.createByteBuffer(buffer.data.limit())
        data.put(buffer.data.duplicate().apply { rewind() }).flip()
        val texture = texture(buffer.size, GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, data)
        return Sampled(buffer.size, texture)
    }

    override fun compile(pass: PostPass): PostProgram {
        init()
        val vertex = compile(GL_VERTEX_SHADER, pass.vertex, "vsh")
        val fragment = try {
            compile(GL_FRAGMENT_SHADER, pass.fragment, "fsh")
        } catch (error: Throwable) {
            gl { glDeleteShader(vertex) }
            throw error
        }
        val program = gl { glCreateProgram() }
        gl { glAttachShader(program, vertex) }
        gl { glAttachShader(program, fragment) }
        gl { glLinkProgram(program) }
        gl { glDeleteShader(vertex) }
        gl { glDeleteShader(fragment) }
        try {
            if (gl { glGetProgrami(program, GL_LINK_STATUS) } == GL_FALSE) throw PostShaderException("Can not link ${pass.vertex} with ${pass.fragment}: ${glGetProgramInfoLog(program)}")
            return reflect(program, pass)
        } catch (error: Throwable) {
            gl { glDeleteProgram(program) }
            throw error
        }
    }

    private fun compile(type: Int, id: ResourceLocation, extension: String): Int {
        val source = PostShaderSource.load(assets, id, extension)
        val shader = gl { glCreateShader(type) }
        gl { glShaderSource(shader, source) }
        gl { glCompileShader(shader) }
        if (gl { glGetShaderi(shader, GL_COMPILE_STATUS) } == GL_FALSE) {
            val log = glGetShaderInfoLog(shader)
            gl { glDeleteShader(shader) }
            throw PostShaderException("Can not compile $id: $log")
        }
        return shader
    }

    private fun reflect(handle: Int, pass: PostPass): Program {
        val blocksAllowed = listOf(PostChain.GLOBALS, PostChain.SAMPLER_INFO) + pass.uniforms.keys
        val samplersAllowed = pass.inputs.map { it.sampler + "Sampler" }
        val attributes = gl { glGetProgrami(handle, GL_ACTIVE_ATTRIBUTES) }
        for (index in 0 until attributes) {
            val name = gl { glGetActiveAttrib(handle, index, BufferUtils.createIntBuffer(1), BufferUtils.createIntBuffer(1)) }
            if (!name.startsWith("gl_")) throw PostShaderException("Post shaders can not have vertex attributes: $name")
        }

        val blocks = HashMap<String, Int>()
        val blockCount = gl { glGetProgrami(handle, GL_ACTIVE_UNIFORM_BLOCKS) }
        for (index in 0 until blockCount) {
            val name = gl { glGetActiveUniformBlockName(handle, index) }
            val slot = blocksAllowed.indexOf(name)
            if (slot < 0) throw PostShaderException("Uniform block $name is not part of the pass interface")
            val binding = binding(slot)
            gl { glUniformBlockBinding(handle, index, binding) }
            blocks[name] = slot
        }

        val samplers = IntArray(pass.inputs.size) { -1 }
        val uniformCount = gl { glGetProgrami(handle, GL_ACTIVE_UNIFORMS) }
        gl { glUseProgram(handle) }
        for (index in 0 until uniformCount) {
            val block = IntArray(1)
            gl { glGetActiveUniformsiv(handle, intArrayOf(index), GL_UNIFORM_BLOCK_INDEX, block) }
            if (block[0] >= 0) continue
            val size = BufferUtils.createIntBuffer(1)
            val type = BufferUtils.createIntBuffer(1)
            val name = gl { glGetActiveUniform(handle, index, size, type) }
            val sampler = samplersAllowed.indexOf(name)
            if (sampler < 0 || type[0] != GL_SAMPLER_2D) throw PostShaderException("Uniform $name is not part of the pass interface")
            gl { glUniform1i(glGetUniformLocation(handle, name), unit(sampler)) }
            samplers[sampler] = unit(sampler)
        }
        gl { glUseProgram(0) }
        system.shader.shader = null
        return Program(handle, blocks, samplers)
    }

    override fun draw(program: PostProgram, output: PostRenderTarget, samplers: List<PostSampler>, blocks: Map<String, ByteBuffer>, blend: PostBlend) {
        program as Program
        system.shader.shader = null
        when (blend) {
            PostBlend.NONE -> system.reset(depthTest = false, blending = false, faceCulling = false)
            PostBlend.OUTLINE -> system.reset(depthTest = false, blending = true, faceCulling = false, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ZERO, destinationAlpha = BlendingFunctions.ONE)
            PostBlend.OVER -> system.reset(depthTest = false, blending = true, faceCulling = false, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        }
        system.polygonMode = PolygonModes.FILL
        bind(output)

        for ((name, slot) in program.blocks) {
            val data = blocks[name] ?: throw IllegalStateException("Missing uniform $name")
            upload(slot, data)
        }
        for ((index, sampler) in samplers.withIndex()) {
            val unit = program.samplers[index]
            if (unit < 0) continue
            val source = sampler.source
            val texture = when {
                sampler.depth -> (source as Target).depthTexture
                source is GlSampled -> source.color
                else -> throw IllegalArgumentException("Not an OpenGL texture: $source")
            }
            gl { glActiveTexture(GL_TEXTURE0 + unit) }
            gl { glBindTexture(GL_TEXTURE_2D, texture) }
            gl { glBindSampler(unit, if (sampler.bilinear) linear else nearest) }
        }
        gl { glUseProgram(program.handle) }
        gl { glBindVertexArray(vao) }
        system.boundVao = vao
        gl { glDrawArrays(GL_TRIANGLES, 0, 3) }
        gl { glUseProgram(0) }
    }

    private fun upload(slot: Int, data: ByteBuffer) {
        val size = maxOf(16, (data.limit() + 15) / 16 * 16)
        if (scratch.capacity() < size) scratch = BufferUtils.createByteBuffer(size)
        scratch.clear()
        scratch.put(data.duplicate().apply { rewind() })
        while (scratch.position() < size) scratch.put(0)
        scratch.flip()
        val buffer = buffers[slot]
        gl { glBindBuffer(GL_UNIFORM_BUFFER, buffer) }
        gl { glBufferData(GL_UNIFORM_BUFFER, scratch, GL_STREAM_DRAW) }
        gl { glBindBufferBase(GL_UNIFORM_BUFFER, bindings[slot], buffer) }
        system.boundBuffer -= GL_UNIFORM_BUFFER
    }

    /**
     * Restores the state the render system caches after post passes changed it directly.
     */
    fun restore() {
        val framebuffer = system.framebuffer
        if (framebuffer is OpenGlFramebuffer) {
            framebuffer.bind()
        } else {
            gl { glBindFramebuffer(GL_FRAMEBUFFER, 0) }
            system.viewport = system.context.window.size
        }
        for (unit in 0 until units) gl { glBindSampler(unit, 0) }
        gl { glActiveTexture(GL_TEXTURE0 + system.framebufferTextureIndex) }
        system.boundTexture = -1
    }

    private interface GlTarget : PostRenderTarget {
        fun bindOutput()
    }

    private interface GlSampled : PostSampled {
        val color: Int
    }

    private class Sampled(override val size: Vec2i, override val color: Int) : GlSampled {
        override fun delete() = gl { glDeleteTextures(color) }
    }

    private inner class Target(override val size: Vec2i, override val color: Int, val depthTexture: Int, val fbo: Int) : GlTarget, GlSampled {
        override val depth get() = depthTexture >= 0

        override fun bindOutput() {
            gl { glBindFramebuffer(GL_FRAMEBUFFER, fbo) }
            system.viewport = size
        }

        override fun delete() {
            gl { glDeleteFramebuffers(fbo) }
            gl { glDeleteTextures(color) }
            if (depthTexture >= 0) gl { glDeleteTextures(depthTexture) }
        }
    }

    private class Main(val framebuffer: OpenGlFramebuffer) : GlTarget, GlSampled {
        override val size get() = framebuffer.size
        override val depth get() = false
        override val color get() = (framebuffer.texture as OpenGlTextureAttachment).id

        override fun bindOutput() = framebuffer.bind()
    }

    private class Program(val handle: Int, val blocks: Map<String, Int>, val samplers: IntArray) : PostProgram {
        override fun delete() = gl { glDeleteProgram(handle) }
    }
}
