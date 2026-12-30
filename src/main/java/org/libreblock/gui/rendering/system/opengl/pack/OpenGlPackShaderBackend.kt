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

import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.exceptions.ShaderLinkingException
import org.libreblock.gui.rendering.exceptions.ShaderLoadingException
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*
import org.lwjgl.system.MemoryStack
import java.nio.ByteBuffer
import java.util.EnumMap
import java.util.IdentityHashMap

class OpenGlPackShaderBackend(private val system: OpenGlRenderSystem) : PackShaderBackend {
    private val textures = OpenGlLayerTextures(system)
    private val atlases = OpenGlAtlasTextures(system)
    private val targets = OpenGlTargetTextures(system)
    private val blocks = EnumMap<PackBlock, Block>(PackBlock::class.java)
    private var lightmap = -1
    private var overlay = -1
    private var stream = -1
    private var capacity = 0
    private var position = 0
    private var indices = -1
    private var lines = -1
    private var quads = 0
    private val buffers = LinkedHashMap<PackBytes, Buffer>(16, 0.75f, true) // least recently used first
    private var sections = -1
    private val orders = IdentityHashMap<IntArray, Order>()
    private var frame = 0
    private val live = HashSet<Program>()

    /** The bytes that the draws of each batch put into its buffer in this frame */
    private val used = LongArray(PackBatch.entries.size)
    private var target = -1
    private var targetSize = 0
    private var targetTexture = -1

    override val defines get() = if (system.zeroToOneDepth) mapOf("RENDERPEARL_DEPTH_IS_ZERO_TO_ONE" to "") else emptyMap()
    override val busy get() = system.programs.busy
    override val stage get() = system.transparency?.stage ?: 0
    override var batch = PackBatch.WORLD

    private class Block(val binding: Int, val buffer: Int) {
        var data: ByteBuffer? = null
    }

    private class Buffer(val buffer: Int, val texture: Int)

    /** The two-dimensional texture of a [unit], or its [buffer] texture */
    private data class Slot(val unit: Int, val buffer: Boolean)

    /** The indices of quads in the order they are sorted in, last drawn in [frame] */
    private class Order(val buffer: Int) {
        var frame = 0
    }

    override fun frame() {
        frame++
        used.fill(0L)
        batch = PackBatch.WORLD
        if (orders.isNotEmpty()) orders.values.removeIf { order -> (frame - order.frame > MAX_UNUSED).also { if (it) gl { glDeleteBuffers(order.buffer) } } }
    }

    private fun delete(texture: Int, buffer: Int) {
        if (texture >= 0) gl { glDeleteTextures(texture) }
        if (buffer >= 0) gl { glDeleteBuffers(buffer) }
    }

    override fun release() {
        system.programs.drop()
        textures.clear()
        atlases.clear()
        targets.clear()
        for (buffer in buffers.values) delete(buffer.texture, buffer.buffer)
        buffers.clear()
        for (order in orders.values) delete(-1, order.buffer)
        orders.clear()
        delete(lightmap, -1)
        lightmap = -1
        delete(overlay, -1)
        overlay = -1
        delete(-1, sections)
        sections = -1
        delete(-1, lines)
        lines = -1
        delete(-1, indices)
        indices = -1
        quads = 0
        delete(targetTexture, -1)
        targetTexture = -1
        if (target >= 0) gl { glDeleteFramebuffers(target) }
        target = -1
        targetSize = 0
        if (live.isEmpty()) { // the vertex arrays of programs point to it
            delete(-1, stream)
            stream = -1
            capacity = 0
            position = 0
        }
        blocks.entries.removeIf { (block, buffer) ->
            if (live.any { block in it.blocks }) return@removeIf false
            delete(-1, buffer.buffer)
            system.releaseUniformBinding(buffer.binding)
            true
        }
        system.boundTexture = -1
        for (target in intArrayOf(GL_ARRAY_BUFFER, GL_ELEMENT_ARRAY_BUFFER, GL_UNIFORM_BUFFER, GL_TEXTURE_BUFFER)) system.boundBuffer -= target // the names can be given again
    }

    private fun block(block: PackBlock) = blocks.getOrPut(block) {
        val created = Block(system.takeUniformBinding(), gl { glGenBuffers() })
        gl { glBindBuffer(GL_UNIFORM_BUFFER, created.buffer) }
        gl { glBufferData(GL_UNIFORM_BUFFER, BufferUtils.createByteBuffer(block.size), GL_DYNAMIC_DRAW) }
        gl { glBindBufferBase(GL_UNIFORM_BUFFER, created.binding, created.buffer) }
        system.boundBuffer -= GL_UNIFORM_BUFFER
        created
    }

    private fun PackProgramSource.stages(): ProgramSource {
        val (vertex, fragment) = code
        return ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, PackShaderSource.counted(vertex)), ProgramSource.Stage(GL_FRAGMENT_SHADER, fragment)), stored = !pack)
    }

    override fun start(source: PackProgramSource) = system.programs.compile(source.stages(), draw = false)

    override fun compile(source: PackProgramSource): PackProgram = keep {
        val handle = link(source)
        try {
            Reflection(handle, source).program().also { live += it }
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
            val fragment = "${source.fragment.file}:" in message.lineSequence().first()
            val stage = if (fragment) source.fragment else source.vertex
            throw PackShaderException(
                "Couldn't compile ${if (fragment) "fragment" else "vertex"} shader for pipeline (${stage.name}): ${stage.translate(message.substringAfter('\n'))}",
                PackProgramSource.pipeline(source.variant),
            )
        } catch (error: ShaderLinkingException) {
            throw PackProgramSource.pipeline(source.variant).let { PackShaderException("Couldn't compile program for pipeline $it: ${error.message?.substringAfter('\n')?.trim()}", it) }
        }
    }

    private fun delete(handle: Int) {
        system.programs.release(handle)
        gl { glDeleteProgram(handle) }
    }

    /** Connects a linked program to what its variant has */
    private inner class Reflection(private val handle: Int, private val source: PackProgramSource) {
        private val variant get() = source.variant
        private val size = BufferUtils.createIntBuffer(1)
        private val type = BufferUtils.createIntBuffer(1)

        private fun fail(name: String): Nothing = throw source.failure("Unable to find shader defined uniform ($name)")

        fun program(): Program {
            val blocks = blocks()
            val samplers = uniforms()
            val inputs = inputs()
            return Program(handle, vertexArray(inputs), source.stride, variant, samplers, blocks)
        }

        private fun inputs(): List<Pair<Int, PackInput>> {
            val inputs = ArrayList<Pair<Int, PackInput>>()
            for (index in 0 until gl { glGetProgrami(handle, GL_ACTIVE_ATTRIBUTES) }) {
                val name = gl { glGetActiveAttrib(handle, index, size, type) }
                if (name.startsWith("gl_")) continue
                val input = variant.inputs.firstOrNull { it.name == name } ?: fail(name)
                inputs += Pair(gl { glGetAttribLocation(handle, name) }, input)
            }
            return inputs
        }

        private fun vertexArray(inputs: List<Pair<Int, PackInput>>): Int {
            val vao = gl { glGenVertexArrays() }
            gl { glBindVertexArray(vao) }
            system.boundVao = vao
            system.bindBuffer(GL_ARRAY_BUFFER, stream())
            point(inputs, source.stride)
            for ((location, _) in inputs) gl { glEnableVertexAttribArray(location) }
            system.boundBuffer -= GL_ELEMENT_ARRAY_BUFFER // each vertex array has its own
            return vao
        }

        private fun blocks() = List(gl { glGetProgrami(handle, GL_ACTIVE_UNIFORM_BLOCKS) }) { index ->
            val name = gl { glGetActiveUniformBlockName(handle, index) }
            val block = variant.blocks.firstOrNull { it.title == name } ?: fail(name)
            gl { glUniformBlockBinding(handle, index, block(block).binding) }
            block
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
                    val name = gl { glGetActiveUniform(handle, index, size, type) }.removeSuffix("[0]")
                    if (name == PackShaderSource.FIRST || name in TRANSPARENCY[variant.stage]) continue
                    val unit = variant.samplers.indexOf(name)
                    if (unit < 0) fail(name)
                    gl { glUniform1iv(glGetUniformLocation(handle, name), IntArray(size[0]) { unit }) } // an array reads the same texture in all elements
                    samplers += name
                }
            } finally {
                gl { glUseProgram(0) }
            }
            return samplers
        }
    }

    /** Reads the [inputs] from the bound vertex buffer. Only once for each vertex array: the threaded driver of NVIDIA draws others with wrong vertices when this changes between draws */
    private fun point(inputs: List<Pair<Int, PackInput>>, stride: Int) {
        for ((location, input) in inputs) {
            val offset = input.offset.toLong()
            when {
                input.type.integer -> gl { glVertexAttribIPointer(location, input.type.components, GL_SHORT, stride, offset) }
                input.type == PackInputType.NORMAL -> gl { glVertexAttribPointer(location, input.type.components, GL_BYTE, true, stride, offset) }
                input.normalized -> gl { glVertexAttribPointer(location, input.type.components, GL_UNSIGNED_BYTE, true, stride, offset) }
                else -> gl { glVertexAttribPointer(location, input.type.components, GL_FLOAT, false, stride, offset) }
            }
        }
    }

    private inner class Program(override val handle: Int, val vao: Int, val stride: Int, variant: PackShaderVariant, samplers: Set<String>, val blocks: List<PackBlock>) : OpenGlPackProgram {
        /** The samplers the program reads, by their texture unit */
        val samplers = variant.samplers.withIndex().filter { it.value in samplers }.map { Pair(it.index, it.value) }

        /** What a draw binds, and what it takes to make textures for it */
        val slots = SCRATCH + this.samplers.map { (unit, sampler) -> Slot(unit, sampler in PackShaderVariant.BUFFERS) }.filter { it !in SCRATCH }
        val stage = variant.stage
        private val transparency = TRANSPARENCY[stage].map { Pair(it, gl { glGetUniformLocation(handle, it) }) }.filter { it.second >= 0 }

        private val firstLocation = gl { glGetUniformLocation(handle, PackShaderSource.FIRST) }
        private var first = 0

        /** Binds the vertices, whose ids are counted from [first] on; the program has to be in use */
        fun bind(first: Int) {
            if (system.boundVao != vao) {
                gl { glBindVertexArray(vao) }
                system.boundVao = vao
                system.boundBuffer -= GL_ELEMENT_ARRAY_BUFFER
            }
            if (firstLocation < 0 || this.first == first) return
            this.first = first
            gl { glUniform1i(firstLocation, first) }
        }

        fun transparency() {
            val targets = system.transparency ?: return
            for ((name, location) in transparency) gl { glUniform1i(location, if (name == BOUNDS) targets.boundsUnit else targets.binsUnit) }
        }

        override fun delete() {
            live -= this
            delete(handle)
            if (system.boundVao == vao) system.boundVao = -1
            gl { glDeleteVertexArrays(vao) }
        }
    }

    override fun set(block: PackBlock, data: ByteBuffer) {
        val previous = blocks[block]?.data
        if (previous === data) return
        system.keepBuffer(GL_UNIFORM_BUFFER) {
            val target = block(block)
            target.data = data
            if (previous == data) return
            MemoryStack.stackPush().use { stack ->
                val padded = stack.calloc(16, block.size)
                padded.put(0, data, 0, data.limit())
                system.bindBuffer(GL_UNIFORM_BUFFER, target.buffer)
                gl { glBufferData(GL_UNIFORM_BUFFER, padded, GL_DYNAMIC_DRAW) }
            }
        }
    }

    override fun lightmap(pixels: ByteBuffer) = keep {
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

    private fun overlay(): Int {
        val pixels = BufferUtils.createByteBuffer(OverlayTexture.TEXELS.size * Int.SIZE_BYTES)
        for (texel in OverlayTexture.TEXELS) pixels.putInt(Integer.reverseBytes((texel shl 8) or (texel ushr 24)))
        val handle = gl { glGenTextures() }
        system.activeTexture(OpenGlLayerTextures.UNIT)
        gl { glBindTexture(GL_TEXTURE_2D, handle) }
        system.boundTexture = -1
        for (parameter in intArrayOf(GL_TEXTURE_MIN_FILTER, GL_TEXTURE_MAG_FILTER)) gl { glTexParameteri(GL_TEXTURE_2D, parameter, GL_LINEAR) }
        for (parameter in intArrayOf(GL_TEXTURE_WRAP_S, GL_TEXTURE_WRAP_T)) gl { glTexParameteri(GL_TEXTURE_2D, parameter, GL_CLAMP_TO_EDGE) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0) }
        gl { glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, OverlayTexture.SIZE, OverlayTexture.SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels.flip()) }
        return handle
    }

    private fun stream(): Int {
        if (stream < 0) stream = gl { glGenBuffers() }
        return stream
    }

    private fun indices(): Int {
        if (indices < 0) indices = gl { glGenBuffers() }
        return indices
    }

    /** Makes room for [bytes] in a part of the [stream] no earlier draw reads; no part of a storage is written twice */
    private fun reserve(bytes: Int) {
        system.bindBuffer(GL_ARRAY_BUFFER, stream())
        if (position + bytes <= capacity) return
        position = 0
        capacity = maxOf(capacity, STREAM, bytes)
        gl { glBufferData(GL_ARRAY_BUFFER, capacity.toLong(), GL_STREAM_DRAW) }
    }

    /** Copies [count] vertices to the [reserve]d place and returns the first one */
    private fun put(vertices: IntArray, first: Int, count: Int, stride: Int): Int {
        val bytes = count * stride
        position = (position + stride - 1) / stride * stride
        val mapped = gl { glMapBufferRange(GL_ARRAY_BUFFER, position.toLong(), bytes.toLong(), GL_MAP_WRITE_BIT or GL_MAP_UNSYNCHRONIZED_BIT or GL_MAP_INVALIDATE_RANGE_BIT) } ?: throw IllegalStateException("Can not map the vertex stream")
        try {
            mapped.asIntBuffer().put(vertices, first * stride / Int.SIZE_BYTES, bytes / Int.SIZE_BYTES)
        } finally {
            gl { glUnmapBuffer(GL_ARRAY_BUFFER) }
        }
        return (position / stride).also { position += bytes }
    }

    private fun upload(vertices: IntArray, first: Int, count: Int, stride: Int): Int {
        reserve((count + 1) * stride)
        return put(vertices, first, count, stride)
    }

    /** The first id of [count] vertices behind what the batch has: whole vertices of their own size from its start */
    private fun id(count: Int, stride: Int): Int {
        val first = (used[batch.ordinal] + stride - 1) / stride
        used[batch.ordinal] = (first + count) * stride
        return first.toInt()
    }

    override fun skip(vertices: Int, stride: Int) {
        id(vertices, stride)
    }

    override fun upload(vertices: List<PackVertices>): List<PackPart> = system.keepBuffer(GL_ARRAY_BUFFER) {
        reserve(vertices.sumOf { (it.quads * 4 + 1) * it.stride })
        vertices.map { PackPart(put(it.data, 0, it.quads * 4, it.stride), id(it.quads * 4, it.stride), it.quads) }
    }

    /** The texture that [sampler] reads, -1 if there is none */
    private fun handle(sampler: String, texture: PackSampled?, others: Map<String, PackSampled>): Int {
        val sampled = when (sampler) {
            LIGHTMAP -> return lightmap
            TERRAIN -> return 0 // each section binds its own
            MAIN -> texture
            else -> others[sampler] ?: if (sampler == OVERLAY) return overlay.takeIf { it >= 0 } ?: overlay().also { overlay = it } else null
        }
        return when (sampled) {
            null -> -1
            is PackTexture -> textures[sampled]
            is PackAtlas -> atlases[sampled.type]
            is PackBytes -> buffer(sampled)
            is PackTarget -> targets[sampled]
        }
    }

    private fun buffer(bytes: PackBytes): Int {
        buffers[bytes]?.let { return it.texture }
        if (bytes.data.size > gl { glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE) }) return -1
        val buffer = Buffer(gl { glGenBuffers() }, gl { glGenTextures() })
        gl { glBindBuffer(GL_TEXTURE_BUFFER, buffer.buffer) }
        gl { glBufferData(GL_TEXTURE_BUFFER, BufferUtils.createByteBuffer(bytes.data.size).put(bytes.data).flip(), GL_STATIC_DRAW) }
        system.activeTexture(OpenGlLayerTextures.UNIT)
        gl { glBindTexture(GL_TEXTURE_BUFFER, buffer.texture) }
        gl { glTexBuffer(GL_TEXTURE_BUFFER, GL_R8I, buffer.buffer) }
        system.boundBuffer -= GL_TEXTURE_BUFFER
        buffers[bytes] = buffer
        if (buffers.size > MAX_BUFFERS) buffers.entries.iterator().run { next().value.also { remove() } }.let {
            gl { glDeleteTextures(it.texture) }
            gl { glDeleteBuffers(it.buffer) }
        }
        return buffer.texture
    }

    private fun handles(program: Program, texture: PackSampled?, others: Map<String, PackSampled>): IntArray? {
        return IntArray(program.samplers.size) { index -> handle(program.samplers[index].second, texture, others).also { if (it < 0) return null } }
    }

    override fun ready(program: PackProgram, texture: PackSampled?, others: Map<String, PackSampled>) = keep((program as Program).slots) { handles(program, texture, others) != null }

    private fun bind(program: Program, handle: (Int) -> Int) {
        for ((index, sampler) in program.samplers.withIndex()) {
            system.activeTexture(sampler.first)
            gl { glBindTexture(if (sampler.second in PackShaderVariant.BUFFERS) GL_TEXTURE_BUFFER else GL_TEXTURE_2D, handle(index)) }
        }
    }

    /** Runs [action], after which everything the caller had in [slots], its texture unit, vertex array, buffers and program are bound again */
    private inline fun <T> keep(slots: List<Slot> = SCRATCH, action: () -> T): T {
        val unit = system.activeTextureUnit.takeIf { it >= 0 } ?: (gl { glGetInteger(GL_ACTIVE_TEXTURE) } - GL_TEXTURE0)
        val vao = system.boundVao
        val array = if (vao >= 0) vao else gl { glGetInteger(GL_VERTEX_ARRAY_BINDING) }
        val texture = system.boundTexture
        val bound = IntArray(slots.size) {
            system.activeTexture(slots[it].unit)
            gl { glGetInteger(if (slots[it].buffer) GL_TEXTURE_BINDING_BUFFER else GL_TEXTURE_BINDING_2D) }
        }
        val buffers = IntArray(BUFFERS.size) { system.bound(BUFFERS[it]) }
        val shader = system.shader.shader
        val program = if (shader == null) gl { glGetInteger(GL_CURRENT_PROGRAM) } else 0 // one the shader management does not know
        try {
            return action()
        } finally {
            for ((index, slot) in slots.withIndex()) {
                system.activeTexture(slot.unit)
                gl { glBindTexture(if (slot.buffer) GL_TEXTURE_BUFFER else GL_TEXTURE_2D, bound[index]) }
            }
            system.activeTexture(unit)
            system.boundTexture = texture
            if (system.boundVao != vao) {
                gl { glBindVertexArray(array) }
                system.boundVao = vao
                system.boundBuffer -= GL_ELEMENT_ARRAY_BUFFER
            }
            for ((index, target) in BUFFERS.withIndex()) system.bindBuffer(target, buffers[index])
            if (shader == null) {
                if (program != 0 && gl { glIsProgram(program) }) gl { glUseProgram(program) }
            } else if (system.shader.shader !== shader) {
                shader.again()
            }
        }
    }

    /** Uses [program] with its samplers for [draw], false if a texture is missing; what the caller uses is there again after it */
    private inline fun use(program: Program, texture: PackSampled?, others: Map<String, PackSampled>, draw: () -> Unit): Boolean = keep(program.slots) {
        val handles = handles(program, texture, others) ?: return@keep false
        system.shader.shader = null
        try {
            gl { glUseProgram(program.handle) }
            if (program.stage != 0) program.transparency()
            bind(program, handles::get)
            draw()
        } finally {
            gl { glUseProgram(0) }
        }
        true
    }

    /** Draws inside of [scissor], the one that was set is there again after it */
    private inline fun clip(scissor: PackScissor?, draw: () -> Unit) {
        if (scissor == null) return draw()
        val enabled = gl { glIsEnabled(GL_SCISSOR_TEST) }
        val box = IntArray(4)
        gl { glGetIntegerv(GL_SCISSOR_BOX, box) }
        try {
            gl { glEnable(GL_SCISSOR_TEST) }
            gl { glScissor(scissor.x, scissor.y, scissor.width, scissor.height) }
            draw()
        } finally {
            gl { glScissor(box[0], box[1], box[2], box[3]) }
            if (!enabled) gl { glDisable(GL_SCISSOR_TEST) }
        }
    }

    /** Binds the indices of at least [quads] quads to the bound vertex array */
    private fun index(quads: Int) {
        system.bindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices())
        if (quads <= this.quads) return
        this.quads = maxOf(quads, this.quads * 2, 1024)
        gl { glBufferData(GL_ELEMENT_ARRAY_BUFFER, IndexUtil.quads(this.quads), GL_STATIC_DRAW) }
    }

    /** Binds the indices of quads in this [order] to the bound vertex array; [once] if they are for one draw */
    private fun index(order: IntArray, start: Int, quads: Int, once: Boolean) {
        fun fill() = gl { glBufferData(GL_ELEMENT_ARRAY_BUFFER, IntArray(quads * 6) { order[start + it / 6] * 4 + QUAD[it % 6] }, if (once) GL_STREAM_DRAW else GL_STATIC_DRAW) }
        if (once) {
            if (lines < 0) lines = gl { glGenBuffers() }
            system.bindBuffer(GL_ELEMENT_ARRAY_BUFFER, lines)
            return fill()
        }
        val known = orders[order]
        val entry = known ?: Order(gl { glGenBuffers() }).also { orders[order] = it }
        entry.frame = frame
        system.bindBuffer(GL_ELEMENT_ARRAY_BUFFER, entry.buffer)
        if (known == null) fill()
    }

    override fun draw(program: PackProgram, texture: PackSampled?, part: PackPart, order: IntArray?, start: Int, quads: Int, others: Map<String, PackSampled>) = use(program as Program, texture, others) {
        program.bind(part.first - part.id)
        if (order == null) index(start + quads) else index(order, start, quads, once = true)
        gl { glDrawElementsBaseVertex(GL_TRIANGLES, quads * 6, GL_UNSIGNED_INT, if (order == null) start * 6L * Int.SIZE_BYTES else 0L, part.first) }
    }

    override fun draw(program: PackProgram, texture: PackSampled?, vertices: IntArray, first: Int, quads: Int, scissor: PackScissor?, others: Map<String, PackSampled>) = use(program as Program, texture, others) {
        val base = upload(vertices, first, quads * 4, program.stride)
        program.bind(base - id(quads * 4, program.stride))
        index(quads)
        clip(scissor) { gl { glDrawElementsBaseVertex(GL_TRIANGLES, quads * 6, GL_UNSIGNED_INT, 0L, base) } }
    }

    override fun shape(program: PackProgram, texture: PackSampled?, vertices: IntArray, count: Int, shape: PackShape, id: Int?, others: Map<String, PackSampled>) = use(program as Program, texture, others) {
        val first = id ?: id(count, program.stride)
        val base = if (program.stride == 0) first else upload(vertices, 0, count, program.stride)
        program.bind(base - first)
        when (shape) {
            PackShape.FAN -> gl { glDrawArrays(GL_TRIANGLE_FAN, base, count) }
            PackShape.STRIP -> gl { glDrawArrays(GL_TRIANGLE_STRIP, base, count) }
            PackShape.LINES -> {
                if (lines < 0) lines = gl { glGenBuffers() }
                system.bindBuffer(GL_ELEMENT_ARRAY_BUFFER, lines)
                gl { glBufferData(GL_ELEMENT_ARRAY_BUFFER, IntArray(count / 4 * 6) { it / 6 * 4 + LINE[it % 6] }, GL_STREAM_DRAW) }
                gl { glDrawElementsBaseVertex(GL_TRIANGLES, count / 4 * 6, GL_UNSIGNED_INT, 0L, base) }
            }
            PackShape.TRIANGLES -> gl { glDrawArrays(GL_TRIANGLES, base, count) }
            PackShape.QUADS -> {
                index(count / 4)
                gl { glDrawElementsBaseVertex(GL_TRIANGLES, count / 4 * 6, GL_UNSIGNED_INT, 0L, base) }
            }
        }
    }

    override fun sections(program: PackProgram, texture: PackSampled, sections: PackSections, others: Map<String, PackSampled>) = use(program as Program, texture, others) {
        val count = sections.buffers.size
        if (count == 0) return@use
        val size = PackSections.INTS * Int.SIZE_BYTES
        val alignment = system.uniformBufferAlignment
        val step = (size + alignment - 1) / alignment * alignment
        val block = block(PackBlock.SECTION)
        if (this.sections < 0) this.sections = gl { glGenBuffers() }
        gl { glBindBuffer(GL_UNIFORM_BUFFER, this.sections) }
        system.boundBuffer -= GL_UNIFORM_BUFFER
        gl { glBufferData(GL_UNIFORM_BUFFER, (count * step).toLong(), GL_STREAM_DRAW) }
        val mapped = gl { glMapBufferRange(GL_UNIFORM_BUFFER, 0L, (count * step).toLong(), GL_MAP_WRITE_BIT or GL_MAP_INVALIDATE_BUFFER_BIT) } ?: throw IllegalStateException("Can not map the sections")
        try {
            val ints = mapped.asIntBuffer()
            for (index in 0 until count) ints.put(index * step / Int.SIZE_BYTES, sections.data, index * PackSections.INTS, PackSections.INTS)
        } finally {
            gl { glUnmapBuffer(GL_UNIFORM_BUFFER) }
        }

        program.bind(0)
        val unit = program.samplers.firstOrNull { it.second == TERRAIN }?.first
        var bound: Any? = null
        val most = sections.quads.max()
        try {
            for (index in 0 until count) {
                val buffer = sections.buffers[index]
                if (unit != null && buffer.texture !== bound) {
                    buffer.bind(unit)
                    bound = buffer.texture
                }
                val order = sections.orders[index]
                if (order == null) index(most) else index(order, 0, sections.quads[index], once = false)
                gl { glBindBufferRange(GL_UNIFORM_BUFFER, block.binding, this.sections, (index * step).toLong(), size.toLong()) }
                gl { glDrawElements(GL_TRIANGLES, sections.quads[index] * 6, GL_UNSIGNED_INT, 0L) }
            }
        } finally {
            gl { glBindBufferBase(GL_UNIFORM_BUFFER, block.binding, block.buffer) }
        }
    }

    private fun target(size: Int) {
        if (targetSize == size) return gl { glBindFramebuffer(GL_FRAMEBUFFER, target) }
        if (target < 0) {
            target = gl { glGenFramebuffers() }
            targetTexture = gl { glGenTextures() }
        }
        system.activeTexture(OpenGlLayerTextures.UNIT)
        gl { glBindTexture(GL_TEXTURE_2D, targetTexture) }
        system.boundTexture = -1
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0) }
        gl { glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, size, size, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, target) }
        gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, targetTexture, 0) }
        targetSize = size
    }

    override fun pixels(program: PackProgram, size: Int): ByteBuffer = keep {
        val pixels = BufferUtils.createByteBuffer(size * size * 4)
        val draw = gl { glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) }
        val read = gl { glGetInteger(GL_READ_FRAMEBUFFER_BINDING) }
        val polygonMode = system.polygonMode
        val capabilities = TARGET_OFF.filter { system[it] }
        val scissor = gl { glIsEnabled(GL_SCISSOR_TEST) }
        val mask = writeAll()
        try {
            target(size)
            gl { glDisable(GL_SCISSOR_TEST) }
            for (capability in capabilities) system.disable(capability)
            system.polygonMode = PolygonModes.FILL
            gl { glViewport(0, 0, size, size) }
            shape(program, null, NO_VERTICES, 3, PackShape.TRIANGLES)
            gl { glReadPixels(0, 0, size, size, GL_RGBA, GL_UNSIGNED_BYTE, pixels) }
        } finally {
            gl { glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw) }
            gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, read) }
            system.viewport.let { gl { glViewport(0, 0, it.x, it.y) } }
            system.polygonMode = polygonMode
            for (capability in capabilities) system.enable(capability)
            if (scissor) gl { glEnable(GL_SCISSOR_TEST) }
            writeOnly(mask)
        }
        pixels
    }

    private companion object {
        const val MAIN = "Sampler0"
        const val OVERLAY = "Sampler1"
        const val LIGHTMAP = "Sampler2"
        const val TERRAIN = "TerrainVertexBuffer"
        const val LIGHTMAP_SIZE = 16
        const val STREAM = 1 shl 22
        const val MAX_BUFFERS = 16
        val NO_VERTICES = IntArray(0)

        /** Where buffers are bound here, other than those of vertex arrays */
        val BUFFERS = intArrayOf(GL_ARRAY_BUFFER, GL_UNIFORM_BUFFER, GL_TEXTURE_BUFFER)

        /** Where textures are made */
        val SCRATCH = listOf(Slot(OpenGlLayerTextures.UNIT, false), Slot(OpenGlLayerTextures.UNIT, true))

        /** The frames after which the indices of an order are deleted if it was not drawn */
        const val MAX_UNUSED = 120
        val QUAD = IndexUtil.quads(1)
        val LINE = intArrayOf(0, 1, 2, 3, 2, 1)
        val TARGET_OFF = listOf(RenderingCapabilities.BLENDING, RenderingCapabilities.DEPTH_TEST, RenderingCapabilities.FACE_CULLING)

        const val BOUNDS = "DepthBoundsSampler"

        /** What a stage of the improved transparency pass can read of the earlier ones */
        val TRANSPARENCY = listOf(emptyList(), emptyList(), listOf(BOUNDS), listOf(BOUNDS, "Bins0", "Bins1"))
    }
}

/** A linked program with the name [handle] */
interface OpenGlPackProgram : PackProgram {
    val handle: Int
}

/** Has every channel written and returns the ones that were, for [writeOnly]; only drawing heeds them, copies of a framebuffer do not */
internal fun writeAll(): ByteBuffer {
    val mask = BufferUtils.createByteBuffer(4)
    gl { glGetBooleanv(GL_COLOR_WRITEMASK, mask) }
    gl { glColorMask(true, true, true, true) }
    return mask
}

internal fun writeOnly(mask: ByteBuffer) = gl { glColorMask(mask[0] != 0.toByte(), mask[1] != 0.toByte(), mask[2] != 0.toByte(), mask[3] != 0.toByte()) }

/** Uses the shader that was in use before a draw; one of a world that was left is not there any more */
internal fun Shader?.again() {
    if (this?.native?.loaded == true) this.use()
}
