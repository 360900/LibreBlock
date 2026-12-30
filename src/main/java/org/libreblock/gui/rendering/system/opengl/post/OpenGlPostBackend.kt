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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.exceptions.ShaderLinkingException
import org.libreblock.gui.rendering.exceptions.ShaderLoadingException
import org.libreblock.gui.rendering.post.*
import org.libreblock.gui.rendering.shader.pack.PackProgram
import org.libreblock.gui.rendering.shader.pack.PackProgramSource
import org.libreblock.gui.rendering.shader.pack.PackShaderException
import org.libreblock.gui.rendering.shader.pack.PackShaderFiles
import org.libreblock.gui.rendering.shader.pack.PackShaderSource
import org.libreblock.gui.rendering.shader.pack.PackShaders
import org.libreblock.gui.rendering.shader.pack.check.SpirvCompiler
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlFramebuffer
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.depth.OpenGlDepthAttachment
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.texture.OpenGlTextureAttachment
import org.libreblock.gui.rendering.system.opengl.pack.OpenGlPackProgram
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL33.*
import java.nio.ByteBuffer

/** Runs post effects. [load] has the shader files as the last reload read them, [integration] the program of a resource pack for [integrateDepth], null if no pack has one. */
class OpenGlPostBackend(private val system: OpenGlRenderSystem, private val load: () -> PackShaderFiles, private val integration: () -> PackProgram?) : PostBackend {
    private val assets get() = system.context.environment.assets
    private var loaded: PackShaderFiles? = null
    private val files get() = loaded ?: load().also { loaded = it }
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
        if (index >= system.textureUnits.limit) throw PostShaderException("Too many post samplers")
        units = maxOf(units, index + 1)
        return index
    }

    private fun binding(index: Int): Int {
        while (bindings.size <= index) {
            bindings += system.takeUniformBinding()
            buffers += gl { glGenBuffers() }
        }
        return bindings[index]
    }

    private fun texture(size: Vec2i, internal: Int, format: Int, type: Int, data: ByteBuffer? = null): Int {
        val texture = gl { glGenTextures() }
        system.activeTexture(unit(0))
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

    private var alphaWrites = true

    fun alpha(write: Boolean) {
        alphaWrites = write
        gl { glColorMask(true, true, true, write) }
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
            gl { glClear(GL_DEPTH_BUFFER_BIT) }
            gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, 0, 0) }
        }
    }

    override fun loadTexture(location: ResourceLocation): PostSampled {
        init()
        val buffer = TextureAssetAccess.standalone(assets, location)
        val data = BufferUtils.createByteBuffer(buffer.data.limit())
        data.put(buffer.data.duplicate().apply { rewind() }).flip()
        val texture = texture(buffer.size, GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, data)
        return Sampled(buffer.size, texture)
    }

    override fun start(passes: List<PostPass>) {
        val seen = HashSet<Interface>()
        for (pass in passes) {
            val source = preloadSource(pass) ?: continue
            val key = bindings(source, pass)
            if (seen.add(key) && key !in programs) system.programs.preload(source)
        }
    }

    fun startIntegration() {
        if (integrate == null && integration() == null) preloadSource(INTEGRATE, PackShaders::builtin)?.let { system.programs.preload(it) }
    }

    private fun preloadSource(pass: PostPass, read: (ResourceLocation) -> PackShaderSource.File? = files) = try {
        source(pass, read).stages()
    } catch (_: PostShaderException) {
        null // compiling reports it
    }

    private val defines get() = if (system.zeroToOneDepth) mapOf("RENDERPEARL_DEPTH_IS_ZERO_TO_ONE" to "") else emptyMap()

    private fun source(pass: PostPass, read: (ResourceLocation) -> PackShaderSource.File? = files) = PostShaderSource.load(pass, defines, read)

    private fun PackProgramSource.stages(): ProgramSource {
        val (vertex, fragment) = try {
            code
        } catch (error: PackShaderException) {
            throw PostShaderException(error.message!!)
        }
        return ProgramSource(listOf(ProgramSource.Stage(GL_VERTEX_SHADER, vertex), ProgramSource.Stage(GL_FRAGMENT_SHADER, fragment)), stored = !pack)
    }

    private val programs = HashMap<Interface, Program>()

    private fun bindings(source: ProgramSource, pass: PostPass) = Interface(source.key, pass.uniforms.keys.toList(), pass.inputs.map { it.sampler })

    private fun link(source: PackProgramSource, pass: PostPass): Program {
        val stages = source.stages()
        // Passes such as the horizontal and vertical blur bind the same inputs and upload their own values.
        val key = bindings(stages, pass)
        programs[key]?.let {
            it.references++
            return it
        }
        val program = link(stages, pass)
        try {
            return reflect(program, pass, key).also { programs[key] = it }
        } catch (error: Throwable) {
            delete(program)
            throw error
        }
    }

    private fun link(source: ProgramSource, pass: PostPass): Int {
        try {
            return system.programs.link(source, listOf(pass.vertex, pass.fragment), "${pass.vertex} with ${pass.fragment}")
        } catch (error: ShaderLoadingException) {
            throw PostShaderException("${error.message?.substringBefore("\n\n\n")}") // without the listing of the code
        } catch (error: ShaderLinkingException) {
            throw PostShaderException("${error.message}")
        }
    }

    private fun delete(program: Int) {
        system.programs.release(program)
        gl { glDeleteProgram(program) }
    }

    /** What the files of a pack can not do, the client's own ones do; the ones of the pack are tried again at every use */
    override fun compile(pass: PostPass): PostProgram {
        init()
        if (files.supplied && SpirvCompiler.missing != null) { // only packs need its libraries, which take long to load
            PostShaderSource.stages(pass).firstOrNull { PackShaders.builtin(it) == null && files(it) != null }?.let { throw PostShaderException("There is no shader compiler on this system for $it", skipped = true) }
            return link(source(pass, PackShaders::builtin), pass)
        }
        try {
            return link(source(pass), pass)
        } catch (error: PostShaderException) {
            val own = try {
                link(source(pass, PackShaders::builtin), pass)
            } catch (_: PostShaderException) {
                throw error
            }
            fallback(error)
            return Fallback(pass, own)
        }
    }

    private fun fallback(error: PostShaderException) = Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "${error.message}\nUsing the client's own shader for it" }

    /** The client's [own] program for a [pass] whose files of a pack failed */
    private inner class Fallback(val pass: PostPass, val own: Program) : PostProgram {
        private var pack: Program? = null

        /** The program for a draw */
        fun use(): Program {
            pack?.let { return it }
            try {
                return link(source(pass), pass).also { pack = it }
            } catch (error: PostShaderException) {
                fallback(error)
                return own
            }
        }

        override fun delete() {
            own.delete()
            pack?.delete()
        }
    }

    private fun use(program: PostProgram) = if (program is Fallback) program.use() else program as Program

    private fun reflect(handle: Int, pass: PostPass, key: Interface): Program {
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
        system.shader.shader = null
        gl { glUseProgram(handle) }
        try {
            val block = IntArray(1)
            val size = BufferUtils.createIntBuffer(1)
            val type = BufferUtils.createIntBuffer(1)
            for (index in 0 until uniformCount) {
                gl { glGetActiveUniformsiv(handle, intArrayOf(index), GL_UNIFORM_BLOCK_INDEX, block) }
                if (block[0] >= 0) continue
                val name = gl { glGetActiveUniform(handle, index, size, type) }.removeSuffix("[0]")
                val sampler = samplersAllowed.indexOf(name)
                if (sampler < 0) throw PostShaderException("Uniform $name is not part of the pass interface")
                val unit = unit(sampler)
                gl { glUniform1iv(glGetUniformLocation(handle, name), IntArray(size[0]) { unit }) } // an array reads the same texture in all elements
                samplers[sampler] = unit
            }
        } finally {
            gl { glUseProgram(0) }
        }
        return Program(handle, blocks, samplers, key)
    }

    override fun draw(program: PostProgram, output: PostRenderTarget, samplers: List<PostSampler>, blocks: Map<String, ByteBuffer>, blend: PostBlend) {
        val program = use(program)
        system.shader.shader = null
        system.reset(depthTest = false, blending = blend != PostBlend.NONE, sourceRGB = blend.sourceRGB, destinationRGB = blend.destinationRGB, sourceAlpha = blend.sourceAlpha, destinationAlpha = blend.destinationAlpha)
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
                sampler.depth -> when (source) {
                    is GlTarget -> source.depthTexture
                    else -> throw IllegalArgumentException("Not an OpenGL depth texture: $source")
                }
                source is GlSampled -> source.color
                else -> throw IllegalArgumentException("Not an OpenGL texture: $source")
            }
            system.activeTexture(unit)
            gl { glBindTexture(GL_TEXTURE_2D, texture) }
            gl { glBindSampler(unit, if (sampler.bilinear) linear else nearest) }
        }
        gl { glUseProgram(program.handle) }
        gl { glBindVertexArray(vao) }
        system.boundVao = vao
        gl { glDrawArrays(GL_TRIANGLES, 0, 3) }
        gl { glUseProgram(0) }
    }

    private var integrate: Program? = null

    /** The program for [integrateDepth] */
    private fun integrate(): Int {
        integration()?.let { return (it as OpenGlPackProgram).handle }
        return (integrate ?: link(source(INTEGRATE, PackShaders::builtin), INTEGRATE).also { integrate = it }).handle
    }

    fun loadIntegration() {
        integrate()
    }

    /** The shader files can be others now; the programs are deleted before, those of a pack can have had more blocks */
    fun reload() {
        loaded = null
        for (buffer in buffers) gl { glDeleteBuffers(buffer) }
        buffers.clear()
        bindings.forEach(system::releaseUniformBinding)
        bindings.clear()
        system.boundBuffer -= GL_UNIFORM_BUFFER // its name can be given again
    }

    override fun integrateDepth(target: Framebuffer, source: Framebuffer) {
        init()
        val depth = (source.depth as? OpenGlDepthAttachment)?.takeIf { it.asTexture }?.id ?: return
        val destination = target as? OpenGlFramebuffer ?: return
        val program = integrate()
        system.shader.shader = null
        destination.bind()
        gl { glUseProgram(program) }
        system.reset(depthTest = true, depth = DepthFunctions.ALWAYS, depthMask = true, blending = false)
        system.polygonMode = PolygonModes.FILL
        gl { glColorMask(false, false, false, false) }
        system.activeTexture(0)
        gl { glBindTexture(GL_TEXTURE_2D, depth) }
        system.boundTexture = depth
        gl { glBindSampler(0, nearest) }
        gl { glBindVertexArray(vao) }
        system.boundVao = vao
        gl { glDrawArrays(GL_TRIANGLES, 0, 3) }
        gl { glBindSampler(0, 0) }
        gl { glBindTexture(GL_TEXTURE_2D, 0) }
        gl { glUseProgram(0) }
        gl { glColorMask(true, true, true, alphaWrites) }
        system.boundTexture = -1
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
            system.viewport = system.context.window.framebufferSize
        }
        for (unit in 0 until units) gl { glBindSampler(unit, 0) }
        system.activeTexture(system.framebufferTextureIndex)
        system.boundTexture = -1
    }

    private interface GlTarget : PostRenderTarget {
        val depthTexture: Int
        fun bindOutput()
    }

    private interface GlSampled : PostSampled {
        val color: Int
    }

    private class Sampled(override val size: Vec2i, override val color: Int) : GlSampled {
        override fun delete() = gl { glDeleteTextures(color) }
    }

    private inner class Target(override val size: Vec2i, override val color: Int, override val depthTexture: Int, val fbo: Int) : GlTarget, GlSampled {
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
        override val depth get() = depthTexture >= 0
        override val color get() = (framebuffer.texture as OpenGlTextureAttachment).id
        override val depthTexture get() = (framebuffer.depth as? OpenGlDepthAttachment)?.takeIf { it.asTexture }?.id ?: -1

        override fun bindOutput() = framebuffer.bindColorOnly()
    }

    private data class Interface(val source: String, val blocks: List<String>, val samplers: List<String>)

    private inner class Program(val handle: Int, val blocks: Map<String, Int>, val samplers: IntArray, private val key: Interface) : PostProgram {
        var references = 1

        override fun delete() {
            if (--references != 0) return
            programs.remove(key)
            delete(handle)
        }
    }

    private companion object {
        val INTEGRATE = PostPass(minecraft("core/screentriangle"), minecraft("core/integrate_depth"), listOf(PostInput.Target("In", PostEffectDefinition.MAIN)), PostEffectDefinition.MAIN)
    }
}
