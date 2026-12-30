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
import org.libreblock.gui.rendering.system.opengl.vendor.NvidiaOpenGlVendor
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
 * Programs used by the last join are linked ahead of the next one. Drivers that benefit from warm-up also draw them offscreen.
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
    private var compiler: ProgramCompiler? = null
    private var nativeParallel = false

    @Volatile
    private var loaded: List<Entry>? = null
    private var reading = false
    private val queue = ArrayDeque<Entry>()
    private val compiling = ArrayList<Pending>()

    /** Whether [busy] already collected programs before [frame]. */
    private var collected = false
    private val warmed = HashMap<String, ArrayDeque<Int>>() // more than one renderer can use the same code
    private val drawn = HashSet<Int>()
    private val retrieve = LinkedHashMap<Int, String>()
    private val linked = HashSet<String>()
    private val requested = HashMap<String, Int>()
    private val unstored = HashSet<String>()
    private var remembered: Map<String, Int> = emptyMap()

    private var target: OpenGlFramebuffer? = null
    private var zero = -1
    private var zeroSize = 0

    fun init(root: Path?) {
        val capabilities = GL.getCapabilities()
        parallel = capabilities.GL_KHR_parallel_shader_compile || capabilities.GL_ARB_parallel_shader_compile
        nativeParallel = parallel && system.vendor == NvidiaOpenGlVendor
        val threads = if (nativeParallel) NVIDIA_COMPILER_THREADS else -1
        if (capabilities.GL_KHR_parallel_shader_compile) gl { KHRParallelShaderCompile.glMaxShaderCompilerThreadsKHR(threads) }
        else if (capabilities.GL_ARB_parallel_shader_compile) gl { ARBParallelShaderCompile.glMaxShaderCompilerThreadsARB(threads) }
        blockBinding = gl { glGetInteger(GL_MAX_UNIFORM_BUFFER_BINDINGS) } - 1
        software = system.softwareRasterizer
        if (!software && blocksLink(system.version)) compiler = createCompiler()
        if (root == null || software) return
        if (capabilities.OpenGL41 || capabilities.GL_ARB_get_program_binary) formats = gl { glGetInteger(GL_NUM_PROGRAM_BINARY_FORMATS) }
        val store = ProgramStore(root, listOf(system.vendorString, system.gpuType, system.version, formats).joinToString("\n"))
        this.store = store
        reading = true
        DefaultThreadPool += { loaded = store.readManifest().mapNotNull { key -> store.readSource(key)?.let { Entry(it, if (formats > 0) store.readBinary(key) else null) } } }
    }

    /** The [store] if it keeps [source] */
    private fun store(source: ProgramSource) = store?.takeIf { source.stored }

    /** A linked program of [source], warmed or from a stored binary if there is one; [files] name the stages and [name] the program in errors */
    fun link(source: ProgramSource, files: List<Any>, name: String): Int {
        val key = source.key
        if (store(source) != null) linked += key
        requested.computeIfPresent(key) { _, count -> if (count > 1) count - 1 else null }
        warmed[key]?.removeFirstOrNull()?.let { return it }
        var started = compiling.firstOrNull { it.source.key == key }?.also { compiling -= it }
        started?.job?.let { job ->
            compiler?.take(job)?.let { return it }
            started = null
        }
        if (started == null && formats > 0) store(source)?.readBinary(key)?.let { binary -> load(binary)?.let { return it } }

        val pending = started ?: start(source)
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
        store(source)?.let { DefaultThreadPool += { it.writeSource(source) } }
        if (formats > 0 && source.stored) retrieve[pending.program] = key
        return pending.program
    }

    /** Starts [source] for a later [link] when compilation can run in parallel. */
    fun compile(source: ProgramSource, draw: Boolean = true) {
        if (software || (!parallel && compiler == null)) return
        val key = source.key
        if (started(key) <= (requested[key] ?: 0)) {
            if (compiler == null && formats > 0 && store(source)?.hasBinary(key) == true) return
            queue.indexOfFirst { it.source.key == key }.let { if (it >= 0) queue.removeAt(it) }
            compiling += begin(source).also { it.draw = draw }
        }
        if (!source.stored) unstored += key
        requested.merge(key, 1, Int::plus)
    }

    /** Starts a program that can be shared, keeping any existing request for its source. */
    internal fun preload(source: ProgramSource) {
        if (source.key !in requested) compile(source)
    }

    private fun started(key: String) = (warmed[key]?.size ?: 0) + compiling.count { it.source.key == key }

    /** The [compile]d programs that were not linked are not needed any more, their join was undone. The next one takes them; what neither it nor the warm-up can use is deleted, and those of resource packs, which can be others then. */
    fun cancel() {
        drop()
        val left = HashMap(remembered)
        for ((key, count) in requested) left.merge(key, count, ::maxOf)
        requested.clear()
        fun unused(key: String) = left.merge(key, -1, Int::plus)!! < 0
        for ((key, programs) in warmed) programs.removeIf { program -> unused(key).also { if (it) delete(program) } }
        warmed.values.removeIf { it.isEmpty() }
        compiling.removeIf { pending -> unused(pending.source.key).also { if (it) discard(pending) } }
    }

    /** Deletes the [compile]d programs that were not linked and are not [stored][ProgramSource.stored]: those of resource packs */
    fun drop() {
        for (key in unstored) {
            requested -= key
            warmed.remove(key)?.forEach(::delete)
        }
        compiling.removeIf { pending -> (pending.source.key in unstored).also { if (it) discard(pending) } }
        unstored.clear()
    }

    /** Whether a program of [compile] is not ready to [link] yet; readies those the driver finished */
    val busy: Boolean get() {
        collect()
        collected = true
        return compiling.any { it.source.key in requested }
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
        for (programs in warmed.values) for (program in programs) delete(program)
        for (pending in compiling) discard(pending)
        warmed.clear()
        compiling.clear()
        requested.clear()
        unstored.clear()
        queue.clear()
        reading = false
        loaded = null
        val sources = programs.values.toList()
        remembered = count(sources)
        queue += sources.map { Entry(it, null) }
        val store = store ?: return
        val keep = linked.toSet()
        DefaultThreadPool += {
            for (source in sources.distinct()) store.writeSource(source)
            store.writeManifest(sources.map { it.key })
            store.prune(keep)
        }
    }

    private fun count(sources: List<ProgramSource>) = sources.groupingBy { it.key }.eachCount()

    /** Saves one binary and, while [warm], links and draws the next remembered program: one a frame, as a driver may compile it after the calls returned */
    fun frame(warm: Boolean) {
        save()
        val collected = collected.also { collected = false }
        if (!warm || software) return
        if (reading) loaded?.let { entries -> queue += entries; remembered = count(entries.map { it.source }); reading = false; loaded = null }
        if (!collected) collect()
        while (queue.isNotEmpty() && compiling.size < MAX_COMPILING) {
            val entry = queue.removeFirst()
            val key = entry.source.key
            if (started(key) >= (remembered[key] ?: 0)) continue // a cancelled join left it
            if (compiler != null) {
                compiling += begin(entry.source)
                continue
            }
            val binary = entry.binary ?: if (formats > 0) store?.readBinary(key) else null
            binary?.let { load(it) }?.let { warm(entry.source, it); break }
            val pending = start(entry.source)
            if (parallel) compiling += pending else finish(pending)?.let { warm(entry.source, it) }
            break
        }
    }

    /** Warms the programs the driver finished, as many as fit into [FRAME_BUDGET] */
    private fun collect() {
        collect(compiling, System::nanoTime, { it.finished != null || ready(it) }) { pending ->
            val program = pending.finished
            if (nativeParallel) {
                finish(pending)?.let { warm(pending.source, it, false) }
                true
            } else if (program == null) {
                pending.finished = finish(pending)
                pending.finished == null
            } else {
                warm(pending.source, program, pending.draw)
                true
            }
        }
    }

    private fun warm(source: ProgramSource, program: Int, draw: Boolean = true) {
        if (draw) draw(program, source)
        warmed.getOrPut(source.key) { ArrayDeque() } += program
    }

    private fun save() {
        val store = store ?: return
        val (program, key) = retrieve.entries.firstOrNull()?.toPair() ?: return
        retrieve -= program
        val binary = binary(program) ?: return
        DefaultThreadPool += { store.writeBinary(key, binary) }
    }

    private fun binary(program: Int): ProgramStore.Binary? {
        val length = gl { glGetProgrami(program, GL_PROGRAM_BINARY_LENGTH) }
        if (length <= 0) return null
        val data = MemoryUtil.memAlloc(length)
        try {
            return MemoryStack.stackPush().use { stack ->
                val format = stack.mallocInt(1)
                val written = stack.mallocInt(1)
                gl { glGetProgramBinary(program, written, format, data) }
                if (written[0] > 0) ProgramStore.Binary(format[0], ByteArray(written[0]).also { data.get(0, it) }) else null
            }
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

    private fun begin(source: ProgramSource): Pending {
        val compiler = compiler ?: return start(source)
        return Pending(source, -1, emptyList(), compiler.submit(source))
    }

    private fun ready(pending: Pending) = pending.job?.done ?: (!parallel || gl { glGetProgrami(pending.program, COMPLETION_STATUS) } == GL_TRUE)

    private fun createCompiler(): ProgramCompiler? {
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, MAX_CONTEXTS)
        val contexts = List(threads) { system.context.window.createSharedContext() }.filterNotNull()
        if (contexts.isEmpty()) return null
        return ProgramCompiler(contexts, attach = { GL.createCapabilities() }, build = ::build, delete = { glDeleteProgram(it) })
    }

    /** Compiler thread: the finished program of [source], from its stored binary if there is one */
    private fun build(source: ProgramSource): Int? {
        if (formats > 0) store(source)?.readBinary(source.key)?.let { load(it) }?.let { glFinish(); return it }
        val pending = start(source)
        val linked = glGetProgrami(pending.program, GL_LINK_STATUS) == GL_TRUE
        for (shader in pending.shaders) glDeleteShader(shader)
        if (!linked) {
            glDeleteProgram(pending.program)
            return null
        }
        glFinish() // the other contexts see the program once this one is done with it
        store(source)?.takeIf { formats > 0 }?.let { store -> binary(pending.program)?.let { store.writeBinary(source.key, it) } }
        return pending.program
    }

    /** Creates an object with a shared context while this thread, not the render thread, waits; null when it failed, or when the driver needs no such context */
    fun create(action: () -> Int?): Int? = compiler?.run(action)

    /** Runs [create] with a shared context on another thread; null when the driver needs no such context */
    fun start(create: () -> Int?) = compiler?.start(create)

    fun destroy() {
        compiler?.close()
        compiler = null
    }

    private fun finish(pending: Pending): Int? {
        pending.job?.let { return it.program }
        if (gl { glGetProgrami(pending.program, GL_LINK_STATUS) } == GL_FALSE) {
            discard(pending)
            return null
        }
        for (shader in pending.shaders) gl { glDeleteShader(shader) }
        pending.shaders = emptyList()
        if (formats > 0 && pending.source.stored) retrieve[pending.program] = pending.source.key
        return pending.program
    }

    private fun discard(pending: Pending) {
        pending.job?.let { compiler?.discard(it); return }
        for (shader in pending.shaders) gl { glDeleteShader(shader) }
        delete(pending.program)
    }

    private fun delete(program: Int) {
        release(program)
        gl { glDeleteProgram(program) }
    }

    /** One tiny draw per render state of [STATES] to a 1 by 1 target in the world framebuffer's formats, with every sampler on its own unit and every uniform block on a zeroed buffer; the program's own uniforms and bindings are restored */
    private fun draw(program: Int, source: ProgramSource) {
        if (software || nativeParallel || !drawn.add(program)) return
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
    /** A program the driver works on, or the [job] of the [compiler] that will have it */
    private class Pending(val source: ProgramSource, val program: Int, var shaders: List<Int>, val job: ProgramCompiler.Job? = null) {
        var draw = true

        /** The linked program, not drawn yet */
        var finished: Int? = null
    }

    companion object {
        private const val MAX_COMPILING = 8
        private const val MAX_CONTEXTS = 4
        private const val NVIDIA_COMPILER_THREADS = 2
        private const val FRAME_BUDGET = 8_000_000L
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

        /**
         * Takes the [ready] ones out of [items] once [step] returned true for them, for as long as [FRAME_BUDGET] is not used up.
         * A slow link consumes the budget before the next step can draw the program.
         */
        internal fun <T> collect(items: MutableList<T>, clock: () -> Long, ready: (T) -> Boolean, step: (T) -> Boolean) {
            val start = clock()
            items.removeIf { item ->
                var done = false
                while (!done && clock() - start < FRAME_BUDGET && ready(item)) done = step(item)
                done
            }
        }

        internal inline fun warmupMode(source: ProgramSource, query: (Int) -> Int): Int {
            if (source.stages.none { it.type == GL_GEOMETRY_SHADER }) return GL_TRIANGLES
            return query(GEOMETRY_INPUT_TYPE_CORE)
        }

        /** Mesa links and loads binaries on the calling thread even with the extension. */
        internal fun blocksLink(version: String) = "Mesa" in version

        internal fun software(renderer: String) = renderer.lowercase().let { name -> SOFTWARE.any { it in name } }
    }
}
