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

import org.libreblock.gui.rendering.exceptions.ShaderLinkingException
import org.libreblock.gui.rendering.exceptions.ShaderLoadingException
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*
import org.lwjgl.system.MemoryStack
import java.nio.ByteBuffer
import java.util.EnumMap

class OpenGlPackShaderBackend(private val system: OpenGlRenderSystem) : PackShaderBackend {
    private val textures = OpenGlLayerTextures(system)
    private val blocks = EnumMap<PackBlock, Block>(PackBlock::class.java)
    private var lightmap = -1
    private var stream = -1
    private var capacity = 0
    private var position = 0
    private var indices = -1
    private var quads = 0

    override val defines get() = if (system.zeroToOneDepth) mapOf("RENDERPEARL_DEPTH_IS_ZERO_TO_ONE" to "") else emptyMap()
    override val busy get() = system.programs.busy
    override val stage get() = system.transparency?.stage ?: 0

    private class Block(val binding: Int, val buffer: Int) {
        var data: ByteBuffer? = null
    }

    private fun block(block: PackBlock) = blocks.getOrPut(block) {
        val created = Block(system.nextUniformBufferIndex++, gl { glGenBuffers() })
        gl { glBindBuffer(GL_UNIFORM_BUFFER, created.buffer) }
        gl { glBufferData(GL_UNIFORM_BUFFER, BufferUtils.createByteBuffer(block.size), GL_DYNAMIC_DRAW) }
        gl { glBindBufferBase(GL_UNIFORM_BUFFER, created.binding, created.buffer) }
        system.boundBuffer -= GL_UNIFORM_BUFFER
        created
    }

    private fun PackProgramSource.stages() = ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, vertex.code), ProgramSource.Stage(GL_FRAGMENT_SHADER, fragment.code)))

    override fun start(source: PackProgramSource) = system.programs.compile(source.stages(), draw = false)

    override fun compile(source: PackProgramSource): PackProgram {
        val handle = link(source)
        try {
            return Reflection(handle, source).program()
        } catch (error: Throwable) {
            delete(handle)
            throw error
        }
    }

    private fun link(source: PackProgramSource): Int {
        try {
            return system.programs.link(source.stages(), listOf(source.vertex.file, source.fragment.file), source.family.name)
        } catch (error: ShaderLoadingException) {
            val message = error.message!!.substringBefore("\n\n\n") // without the listing of the code
            val stage = if ("${source.fragment.file}:" in message.lineSequence().first()) source.fragment else source.vertex
            throw source.failure("${stage.file} does not compile:\n${stage.translate(message.substringAfter('\n'))}")
        } catch (error: ShaderLinkingException) {
            throw source.failure("${source.vertex.file} and ${source.fragment.file} do not link: ${error.message?.substringAfter('\n')?.trim()}")
        }
    }

    private fun delete(handle: Int) {
        system.programs.release(handle)
        gl { glDeleteProgram(handle) }
    }

    /** Checks what a linked program uses against what its variant has, and connects it */
    private inner class Reflection(private val handle: Int, private val source: PackProgramSource) {
        private val variant get() = source.variant
        private val size = BufferUtils.createIntBuffer(1)
        private val type = BufferUtils.createIntBuffer(1)

        private fun fail(kind: String, name: String, problem: String): Nothing = throw source.failure("${source.find(name)}: $kind $name $problem")

        fun program(): PackProgram {
            blocks()
            val samplers = uniforms()
            return Program(handle, vertexArray(), source.family.stride, variant, samplers)
        }

        private fun vertexArray(): Int {
            val inputs = ArrayList<Pair<Int, PackInput>>()
            for (index in 0 until gl { glGetProgrami(handle, GL_ACTIVE_ATTRIBUTES) }) {
                val name = gl { glGetActiveAttrib(handle, index, size, type) }
                if (name.startsWith("gl_")) continue
                val input = variant.inputs.firstOrNull { it.name == name } ?: fail("Vertex input", name, "is not there for this variant")
                if (type[0] !in input.type.accepted) fail("Vertex input", name, "does not fit a ${input.type.name.lowercase()}")
                inputs += Pair(gl { glGetAttribLocation(handle, name) }, input)
            }
            val vao = gl { glGenVertexArrays() }
            gl { glBindVertexArray(vao) }
            system.boundVao = vao
            system.bindBuffer(GL_ARRAY_BUFFER, stream())
            val stride = source.family.stride
            for ((location, input) in inputs) {
                val offset = input.offset.toLong()
                when {
                    input.type.integer -> gl { glVertexAttribIPointer(location, input.type.components, GL_SHORT, stride, offset) }
                    input.normalized -> gl { glVertexAttribPointer(location, input.type.components, GL_UNSIGNED_BYTE, true, stride, offset) }
                    else -> gl { glVertexAttribPointer(location, input.type.components, GL_FLOAT, false, stride, offset) }
                }
                gl { glEnableVertexAttribArray(location) }
            }
            gl { glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices()) }
            system.boundBuffer -= GL_ELEMENT_ARRAY_BUFFER
            return vao
        }

        private fun blocks() {
            for (index in 0 until gl { glGetProgrami(handle, GL_ACTIVE_UNIFORM_BLOCKS) }) {
                val name = gl { glGetActiveUniformBlockName(handle, index) }
                val block = variant.blocks.firstOrNull { it.title == name } ?: fail("Uniform block", name, "is not there for this variant")
                val size = gl { glGetActiveUniformBlocki(handle, index, GL_UNIFORM_BLOCK_DATA_SIZE) }
                if (size > block.size) fail("Uniform block", name, "has $size bytes and not ${block.size}")
                gl { glUniformBlockBinding(handle, index, block(block).binding) }
            }
        }

        private fun uniforms(): Set<String> {
            val samplers = HashSet<String>()
            system.shader.shader = null
            gl { glUseProgram(handle) }
            try {
                for (index in 0 until gl { glGetProgrami(handle, GL_ACTIVE_UNIFORMS) }) {
                    val block = IntArray(1)
                    gl { glGetActiveUniformsiv(handle, intArrayOf(index), GL_UNIFORM_BLOCK_INDEX, block) }
                    if (block[0] >= 0) continue
                    val name = gl { glGetActiveUniform(handle, index, size, type) }
                    if (name in TRANSPARENCY[variant.stage]) continue
                    val unit = variant.samplers.indexOf(name)
                    if (unit < 0) fail("Uniform", name, "is not there for this variant")
                    if (type[0] in REFUSED) fail("Uniform", name, "is not a sampler2D")
                    gl { glUniform1i(glGetUniformLocation(handle, name), unit) }
                    samplers += name
                }
            } finally {
                gl { glUseProgram(0) }
            }
            return samplers
        }
    }

    private inner class Program(val handle: Int, val vao: Int, val stride: Int, variant: PackShaderVariant, samplers: Set<String>) : PackProgram {
        val lightmap = LIGHTMAP in samplers
        val lightmapUnit = variant.samplers.indexOf(LIGHTMAP)
        val stage = variant.stage
        private val transparency = TRANSPARENCY[stage].map { Pair(it, gl { glGetUniformLocation(handle, it) }) }.filter { it.second >= 0 }

        fun transparency() {
            val targets = system.transparency ?: return
            for ((name, location) in transparency) gl { glUniform1i(location, if (name == BOUNDS) targets.boundsUnit else targets.binsUnit) }
        }

        override fun delete() {
            delete(handle)
            if (system.boundVao == vao) system.boundVao = -1
            gl { glDeleteVertexArrays(vao) }
        }
    }

    override fun set(block: PackBlock, data: ByteBuffer) {
        val target = block(block)
        val previous = target.data
        if (previous === data) return
        target.data = data
        if (previous == data) return
        MemoryStack.stackPush().use { stack ->
            val padded = stack.calloc(16, block.size)
            padded.put(0, data, 0, data.limit())
            gl { glBindBuffer(GL_UNIFORM_BUFFER, target.buffer) }
            gl { glBufferData(GL_UNIFORM_BUFFER, padded, GL_DYNAMIC_DRAW) }
            system.boundBuffer -= GL_UNIFORM_BUFFER
        }
    }

    override fun lightmap(pixels: ByteBuffer) {
        system.activeTexture(OpenGlLayerTextures.UNIT)
        val created = lightmap < 0
        if (created) lightmap = gl { glGenTextures() }
        gl { glBindTexture(GL_TEXTURE_2D, lightmap) }
        system.boundTexture = -1
        if (created) {
            for (parameter in intArrayOf(GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER)) gl { glTexParameteri(GL_TEXTURE_2D, parameter, GL_LINEAR) }
            for (parameter in intArrayOf(GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T)) gl { glTexParameteri(GL_TEXTURE_2D, parameter, GL_CLAMP_TO_EDGE) }
            gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0) }
        }
        gl { glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, LIGHTMAP_SIZE, LIGHTMAP_SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels) }
    }

    private fun stream(): Int {
        if (stream < 0) stream = gl { glGenBuffers() }
        return stream
    }

    private fun indices(): Int {
        if (indices < 0) indices = gl { glGenBuffers() }
        return indices
    }

    /** Copies the vertices of [quads] quads into a part of the [stream] no earlier draw reads, and returns the first vertex; no part of a storage is written twice */
    private fun upload(vertices: IntArray, first: Int, quads: Int, stride: Int): Int {
        val quad = 4 * stride
        val bytes = quads * quad
        position = (position + quad - 1) / quad * quad // shaders can count the corners of a quad
        system.bindBuffer(GL_ARRAY_BUFFER, stream())
        if (position + bytes > capacity) {
            capacity = maxOf(capacity, STREAM, bytes)
            position = 0
            gl { glBufferData(GL_ARRAY_BUFFER, capacity.toLong(), GL_STREAM_DRAW) }
        }
        val mapped = gl { glMapBufferRange(GL_ARRAY_BUFFER, position.toLong(), bytes.toLong(), GL_MAP_WRITE_BIT or GL_MAP_UNSYNCHRONIZED_BIT or GL_MAP_INVALIDATE_RANGE_BIT) } ?: throw IllegalStateException("Can not map the vertex stream")
        mapped.asIntBuffer().put(vertices, first * stride / Int.SIZE_BYTES, bytes / Int.SIZE_BYTES)
        gl { glUnmapBuffer(GL_ARRAY_BUFFER) }
        return (position / stride).also { position += bytes }
    }

    override fun draw(program: PackProgram, texture: PackTexture, vertices: IntArray, first: Int, quads: Int, scissor: PackScissor?): Boolean {
        program as Program
        val copy = textures[texture]
        if (copy < 0) return false
        val previous = system.shader.shader
        system.shader.shader = null
        gl { glUseProgram(program.handle) }
        if (program.stage != 0) program.transparency()
        if (program.lightmap) {
            system.activeTexture(program.lightmapUnit)
            gl { glBindTexture(GL_TEXTURE_2D, this.lightmap) }
        }
        system.activeTexture(OpenGlLayerTextures.UNIT)
        gl { glBindTexture(GL_TEXTURE_2D, copy) }
        system.boundTexture = -1

        val base = upload(vertices, first, quads, program.stride)
        if (system.boundVao != program.vao) {
            gl { glBindVertexArray(program.vao) }
            system.boundVao = program.vao
            system.boundBuffer -= GL_ELEMENT_ARRAY_BUFFER
        }
        if (quads > this.quads) {
            this.quads = maxOf(quads, this.quads * 2, 1024)
            gl { glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices) }
            gl { glBufferData(GL_ELEMENT_ARRAY_BUFFER, IndexUtil.quads(this.quads), GL_STATIC_DRAW) }
        }
        if (scissor != null) {
            gl { glEnable(GL_SCISSOR_TEST) }
            gl { glScissor(scissor.x, scissor.y, scissor.width, scissor.height) }
        }
        gl { glDrawElementsBaseVertex(GL_TRIANGLES, quads * 6, GL_UNSIGNED_INT, 0L, base) }
        if (scissor != null) gl { glDisable(GL_SCISSOR_TEST) }
        gl { glUseProgram(0) }
        previous?.use()
        return true
    }

    private companion object {
        const val LIGHTMAP = "Sampler2"
        const val LIGHTMAP_SIZE = 16
        const val STREAM = 1 shl 22

        const val BOUNDS = "DepthBoundsSampler"

        /** What a stage of the improved transparency pass can read of the earlier ones */
        val TRANSPARENCY = listOf(emptyList(), emptyList(), listOf(BOUNDS), listOf(BOUNDS, "Bins0", "Bins1"))

        /** Samplers no texture of a draw fits */
        val REFUSED = setOf(
            GL_SAMPLER_1D, GL_INT_SAMPLER_1D, GL_UNSIGNED_INT_SAMPLER_1D, GL_SAMPLER_1D_SHADOW, GL_SAMPLER_1D_ARRAY, GL_INT_SAMPLER_1D_ARRAY, GL_UNSIGNED_INT_SAMPLER_1D_ARRAY, GL_SAMPLER_1D_ARRAY_SHADOW,
            GL_SAMPLER_3D, GL_INT_SAMPLER_3D, GL_UNSIGNED_INT_SAMPLER_3D, GL_SAMPLER_BUFFER, GL_INT_SAMPLER_BUFFER, GL_UNSIGNED_INT_SAMPLER_BUFFER,
        )

        /** A shader can read fewer components than there are */
        val PackInputType.accepted get() = (if (integer) listOf(GL_INT, GL_INT_VEC2, GL_INT_VEC3, GL_INT_VEC4) else listOf(GL_FLOAT, GL_FLOAT_VEC2, GL_FLOAT_VEC3, GL_FLOAT_VEC4)).take(components)
    }
}
