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

package org.libreblock.gui.rendering.system.opengl.shader.cache

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import org.libreblock.gui.rendering.exceptions.ShaderLinkingException
import org.libreblock.gui.rendering.exceptions.ShaderLoadingException
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlFramebuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.ARBParallelShaderCompile
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL43.*
import org.lwjgl.opengl.KHRParallelShaderCompile
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import java.nio.file.Path

/**
 * Linked programs by the hash of their final sources.
 * The programs the last join used are linked again while no world is attached and drawn once per render state to an offscreen target, so the driver has compiled them and their variants before the next join takes them.
 * Driver binaries (GL_ARB_get_program_binary) are kept between runs in a [ProgramStore].
 * Software rasterizers link on demand, without this warm-up or stored binaries: they compile for the exact textures and render states of a draw, which the offscreen draws here do not have, so these would only cost time.
 */
class OpenGlProgramCache(private val system: OpenGlRenderSystem) {
    private var store: ProgramStore? = null
    private var formats = 0
    private var parallel = false
    private var blockBinding = -1
    private var software = false

    @Volatile
    private var loaded: List<Entry>? = null
    private var reading = false
    private val queue = ArrayDeque<Entry>()
    private val compiling = ArrayList<Pending>()
    private val warmed = HashMap<String, Int>()
    private val drawn = HashSet<Int>()
    private val retrieve = LinkedHashMap<Int, String>()
    private val linked = HashSet<String>()

    private var target: OpenGlFramebuffer? = null
    private var zero = -1
    private var zeroSize = 0

    fun init(root: Path?) {
        val capabilities = GL.getCapabilities()
        parallel = capabilities.GL_KHR_parallel_shader_compile || capabilities.GL_ARB_parallel_shader_compile
        if (capabilities.GL_KHR_parallel_shader_compile) gl { KHRParallelShaderCompile.glMaxShaderCompilerThreadsKHR(-1) } else if (capabilities.GL_ARB_parallel_shader_compile) gl { ARBParallelShaderCompile.glMaxShaderCompilerThreadsARB(-1) }
        blockBinding = gl { glGetInteger(GL_MAX_UNIFORM_BUFFER_BINDINGS) } - 1
        software = software(system.gpuType)
        if (root == null || software) return
        if (capabilities.OpenGL41 || capabilities.GL_ARB_get_program_binary) formats = gl { glGetInteger(GL_NUM_PROGRAM_BINARY_FORMATS) }
        val store = ProgramStore(root, listOf(system.vendorString, system.gpuType, system.version, formats).joinToString("\n"))
        this.store = store
        reading = true
        DefaultThreadPool += { loaded = store.readManifest().mapNotNull { key -> store.readSource(key)?.let { Entry(it, if (formats > 0) store.readBinary(key) else null) } } }
    }

    /** A linked program of [source], warmed or from a stored binary if there is one; [files] name the stages and [name] the program in errors */
    fun link(source: ProgramSource, files: List<Any>, name: String): Int {
        val key = source.key
        linked += key
        warmed.remove(key)?.let { return it }
        compiling.firstOrNull { it.source.key == key }?.let { compiling -= it; finish(it)?.let { program -> return program } }
        if (formats > 0) store?.readBinary(key)?.let { binary -> load(binary)?.let { return it } }

        val pending = start(source)
        for ((index, shader) in pending.shaders.withIndex()) {
            if (gl { glGetShaderi(shader, GL_COMPILE_STATUS) } != GL_FALSE) continue
            val log = gl { glGetShaderInfoLog(shader) }
            discard(pending)
            throw ShaderLoadingException("Can not load shader: ${files[index]}:\n$log", source.stages[index].code)
        }
        if (gl { glGetProgrami(pending.program, GL_LINK_STATUS) } == GL_FALSE) {
            val log = gl { glGetProgramInfoLog(pending.program) }.trim()
            discard(pending)
            throw ShaderLinkingException("Can not link shaders: $name: \n $log")
        }
        for ((index, shader) in pending.shaders.withIndex()) {
            val info = gl { glGetShaderInfoLog(shader) }.trim()
            if (info.isNotEmpty()) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Shader ${files[index]} compiled with messages:\n$info" }
        }
        val info = gl { glGetProgramInfoLog(pending.program) }.trim()
        if (info.isNotEmpty()) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Shaders $name linked with messages:\n$info" }
        for (shader in pending.shaders) gl { glDeleteShader(shader) }
        store?.let { DefaultThreadPool += { it.writeSource(source) } }
        if (formats > 0) retrieve[pending.program] = key
        return pending.program
    }

    /** Forgets [program] before it is deleted */
    fun release(program: Int) {
        drawn -= program
        retrieve -= program
    }

    /**
     * The programs of a world that just attached, with their sources: each is drawn once if it was not warmed, what was warmed for another version of the shaders is deleted,
     * and the programs are remembered for the warm-up before the next join (in this run and the next).
     */
    fun remember(programs: Map<Int, ProgramSource>) {
        for ((program, source) in programs) draw(program, source)
        for (program in warmed.values) delete(program)
        for (pending in compiling) discard(pending)
        warmed.clear()
        compiling.clear()
        queue.clear()
        reading = false
        loaded = null
        val sources = programs.values.distinctBy { it.key }
        queue += sources.map { Entry(it, null) }
        val store = store ?: return
        val keep = linked.toSet()
        DefaultThreadPool += {
            for (source in sources) store.writeSource(source)
            store.writeManifest(sources.map { it.key })
            store.prune(keep)
        }
    }

    /** Saves one binary and, while [warm], links and draws the next remembered program: one a frame, as a driver may compile it after the calls returned */
    fun frame(warm: Boolean) {
        save()
        if (!warm || software) return
        if (reading) loaded?.let { queue += it; reading = false; loaded = null }
        compiling.removeIf { pending -> (!parallel || gl { glGetProgrami(pending.program, COMPLETION_STATUS) } == GL_TRUE).also { if (it) finish(pending)?.let { program -> warm(pending.source, program) } } }
        while (queue.isNotEmpty() && compiling.size < MAX_COMPILING) {
            val entry = queue.removeFirst()
            val key = entry.source.key
            if (key in warmed || compiling.any { it.source.key == key }) continue
            val binary = entry.binary ?: if (formats > 0) store?.readBinary(key) else null
            binary?.let { load(it) }?.let { warm(entry.source, it); break }
            val pending = start(entry.source)
            if (parallel) compiling += pending else finish(pending)?.let { warm(entry.source, it) }
            break
        }
    }

    private fun warm(source: ProgramSource, program: Int) {
        draw(program, source)
        warmed.put(source.key, program)?.let { delete(it) }
    }

    private fun save() {
        val store = store ?: return
        val (program, key) = retrieve.entries.firstOrNull()?.toPair() ?: return
        retrieve -= program
        val length = gl { glGetProgrami(program, GL_PROGRAM_BINARY_LENGTH) }
        if (length <= 0) return
        val data = MemoryUtil.memAlloc(length)
        try {
            val binary = MemoryStack.stackPush().use { stack ->
                val format = stack.mallocInt(1)
                gl { glGetProgramBinary(program, null, format, data) }
                ProgramStore.Binary(format[0], ByteArray(length).also { data.get(0, it) })
            }
            DefaultThreadPool += { store.writeBinary(key, binary) }
        } finally {
            MemoryUtil.memFree(data)
        }
    }

    private fun load(binary: ProgramStore.Binary): Int? {
        val program = gl { glCreateProgram() }
        val data = MemoryUtil.memAlloc(binary.data.size).put(0, binary.data)
        try {
            gl { glProgramBinary(program, binary.format, data) }
        } finally {
            MemoryUtil.memFree(data)
        }
        if (gl { glGetProgrami(program, GL_LINK_STATUS) } == GL_TRUE) return program
        gl { glDeleteProgram(program) }
        return null
    }

    private fun start(source: ProgramSource): Pending {
        val program = gl { glCreateProgram() }
        if (formats > 0) gl { glProgramParameteri(program, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE) }
        val shaders = source.stages.map { stage ->
            gl { glCreateShader(stage.type) }.also {
                gl { glShaderSource(it, stage.code) }
                gl { glCompileShader(it) }
                gl { glAttachShader(program, it) }
            }
        }
        gl { glLinkProgram(program) }
        return Pending(source, program, shaders)
    }

    private fun finish(pending: Pending): Int? {
        if (gl { glGetProgrami(pending.program, GL_LINK_STATUS) } == GL_FALSE) {
            discard(pending)
            return null
        }
        for (shader in pending.shaders) gl { glDeleteShader(shader) }
        if (formats > 0) retrieve[pending.program] = pending.source.key
        return pending.program
    }

    private fun discard(pending: Pending) {
        for (shader in pending.shaders) gl { glDeleteShader(shader) }
        gl { glDeleteProgram(pending.program) }
    }

    private fun delete(program: Int) {
        release(program)
        gl { glDeleteProgram(program) }
    }

    /** One tiny draw per render state of [STATES] to a 1 by 1 target in the world framebuffer's formats, with every sampler on its own unit and every uniform block on a zeroed buffer; the program's own uniforms and bindings are restored */
    private fun draw(program: Int, source: ProgramSource) {
        if (software || !drawn.add(program)) return
        val target = target ?: system.createFramebuffer(Vec2i(1, 1), 1.0f, TextureModes.NEAREST, DepthModes.DEPTH32F).apply { init() }.also { target = it }
        val framebuffer = system.framebuffer
        val settings = system.settings
        system.shader.shader = null
        system.framebuffer = target
        gl { glUseProgram(program) }
        val restore = bind(program)
        if (restore != null) {
            val mode = warmupMode(source) { parameter -> gl { glGetProgrami(program, parameter) } }
            for (state in STATES) {
                system.set(state)
                system.drawArrays(mode, 3)
            }
            restore()
        }
        gl { glUseProgram(0) }
        system.set(settings)
        system.framebuffer = framebuffer
    }

    private fun bind(program: Int): (() -> Unit)? {
        val restore = ArrayList<() -> Unit>()
        var unit = 0
        MemoryStack.stackPush().use { stack ->
            val size = stack.mallocInt(1)
            val type = stack.mallocInt(1)
            for (index in 0 until gl { glGetProgrami(program, GL_ACTIVE_UNIFORMS) }) {
                val name = gl { glGetActiveUniform(program, index, size, type) }
                if (type[0] !in SAMPLERS) continue
                for (element in 0 until size[0]) {
                    val location = gl { glGetUniformLocation(program, if (size[0] > 1) name.removeSuffix("[0]") + "[$element]" else name) }
                    if (location < 0) continue
                    val previous = gl { glGetUniformi(program, location) }
                    gl { glUniform1i(location, unit++) }
                    restore += { gl { glUniform1i(location, previous) } }
                }
            }
        }
        val blocks = gl { glGetProgrami(program, GL_ACTIVE_UNIFORM_BLOCKS) }
        if (unit > system.textureUnits.limit || (blocks > 0 && system.nextUniformBufferIndex >= blockBinding)) return null.also { restore.forEach { it() } }
        for (block in 0 until blocks) {
            val previous = gl { glGetActiveUniformBlocki(program, block, GL_UNIFORM_BLOCK_BINDING) }
            zero(gl { glGetActiveUniformBlocki(program, block, GL_UNIFORM_BLOCK_DATA_SIZE) })
            gl { glUniformBlockBinding(program, block, blockBinding) }
            restore += { gl { glUniformBlockBinding(program, block, previous) } }
        }
        return { restore.forEach { it() } }
    }

    private fun zero(size: Int) {
        if (zero >= 0 && size <= zeroSize) return
        if (zero < 0) zero = gl { glGenBuffers() }
        zeroSize = maxOf(size, zeroSize, 1024)
        gl { glBindBufferBase(GL_UNIFORM_BUFFER, blockBinding, zero) }
        system.boundBuffer.put(GL_UNIFORM_BUFFER, zero)
        val data = MemoryUtil.memCalloc(zeroSize)
        try {
            gl { glBufferData(GL_UNIFORM_BUFFER, data, GL_STATIC_DRAW) }
        } finally {
            MemoryUtil.memFree(data)
        }
    }

    private class Entry(val source: ProgramSource, val binary: ProgramStore.Binary?)
    private class Pending(val source: ProgramSource, val program: Int, val shaders: List<Int>)

    companion object {
        private const val MAX_COMPILING = 8
        private val SOFTWARE = listOf("llvmpipe", "softpipe", "swiftshader", "software rasterizer")
        private const val COMPLETION_STATUS = KHRParallelShaderCompile.GL_COMPLETION_STATUS_KHR
        // LWJGL 3.4.1 defines GL_GEOMETRY_INPUT_TYPE as the ARB/EXT token (0x8DDB), not the OpenGL 3.2 core token.
        private const val GEOMETRY_INPUT_TYPE_CORE = 0x8917
        private val STATES = listOf(
            RenderSettings(),
            RenderSettings(faceCulling = false, depthMask = false, blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA),
        )
        private val SAMPLERS = setOf(
            GL_SAMPLER_1D, GL_SAMPLER_2D, GL_SAMPLER_3D, GL_SAMPLER_CUBE, GL_SAMPLER_2D_SHADOW, GL_SAMPLER_2D_ARRAY, GL_SAMPLER_2D_ARRAY_SHADOW, GL_SAMPLER_BUFFER, GL_SAMPLER_2D_MULTISAMPLE,
            GL_INT_SAMPLER_2D, GL_INT_SAMPLER_3D, GL_INT_SAMPLER_2D_ARRAY, GL_INT_SAMPLER_BUFFER,
            GL_UNSIGNED_INT_SAMPLER_2D, GL_UNSIGNED_INT_SAMPLER_3D, GL_UNSIGNED_INT_SAMPLER_2D_ARRAY, GL_UNSIGNED_INT_SAMPLER_BUFFER,
        )

        internal inline fun warmupMode(source: ProgramSource, query: (Int) -> Int): Int {
            if (source.stages.none { it.type == GL_GEOMETRY_SHADER }) return GL_TRIANGLES
            return query(GEOMETRY_INPUT_TYPE_CORE)
        }

        fun software(renderer: String) = renderer.lowercase().let { name -> SOFTWARE.any { it in name } }
    }
}
