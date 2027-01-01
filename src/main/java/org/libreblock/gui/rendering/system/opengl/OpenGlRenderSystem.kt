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

package org.libreblock.gui.rendering.system.opengl

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.system.base.*
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.FramebufferState
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.driver.DriverHacks
import org.libreblock.gui.rendering.system.base.query.QueryTypes
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlUtil.gl
import org.libreblock.gui.rendering.system.opengl.buffer.FloatOpenGlBuffer
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlFramebuffer
import org.libreblock.gui.rendering.system.opengl.buffer.texel.OpenGlArenaTexelBuffer
import org.libreblock.gui.rendering.system.opengl.buffer.texel.OpenGlTexelArena
import org.libreblock.gui.rendering.system.opengl.buffer.texel.OpenGlTexelBuffer
import org.libreblock.gui.rendering.system.opengl.buffer.uniform.FloatOpenGlUniformBuffer
import org.libreblock.gui.rendering.system.opengl.buffer.vertex.OpenGlIndexBuffer
import org.libreblock.gui.rendering.system.opengl.buffer.vertex.OpenGlVertexBuffer
import org.libreblock.gui.rendering.system.opengl.error.OpenGlError
import org.libreblock.gui.rendering.system.opengl.error.OpenGlException
import org.libreblock.gui.rendering.system.opengl.query.OpenGlQuery
import org.libreblock.gui.rendering.system.opengl.shader.OpenGlShaderManagement
import org.libreblock.gui.rendering.system.opengl.shader.cache.OpenGlProgramCache
import org.libreblock.gui.rendering.system.opengl.texture.LayerRevisions
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlArrayStorage
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlFloatTable
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlTransparencyTargets
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlWaterMaskTarget
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureManager
import org.libreblock.gui.rendering.system.opengl.vendor.OpenGlVendor
import org.libreblock.gui.rendering.util.mesh.builder.quad.IndexUtil
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.Cleanup
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.logging.LogOptions
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import org.lwjgl.PointerBuffer
import org.lwjgl.opengl.EXTTextureFilterAnisotropic
import org.lwjgl.opengl.GL
import org.lwjgl.opengl.GL20
import org.lwjgl.opengl.GL30.*
import org.lwjgl.opengl.GL31.GL_UNIFORM_BUFFER
import org.lwjgl.opengl.GL31.GL_UNIFORM_BUFFER_BINDING
import org.lwjgl.opengl.GL31.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT
import org.lwjgl.opengl.GL32
import org.lwjgl.opengl.GL33
import org.lwjgl.opengl.GL43.GL_DEBUG_OUTPUT
import org.lwjgl.opengl.GL43.GL_MAX_DEBUG_LOGGED_MESSAGES
import org.lwjgl.opengl.GL45
import org.lwjgl.opengl.GL15C.nglBufferSubData
import org.lwjgl.system.MemoryUtil.memAddress0
import org.lwjgl.system.MemoryUtil.memAllocInt
import org.lwjgl.system.MemoryUtil.memAllocPointer
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.util.TreeSet

class OpenGlRenderSystem(
    val context: RenderContext,
    val log: Boolean = LogOptions.verbose,
) : RenderSystem {
    override val shader = OpenGlShaderManagement(this)
    val programs = OpenGlProgramCache(this)
    private var thread: Thread? = null
    private val capabilities: MutableSet<RenderingCapabilities> = RenderingCapabilities.set()
    override lateinit var vendor: OpenGlVendor
        private set
    override var active: Boolean = false
        private set
    override var zeroToOneDepth = false
        private set

    val llvmpipe: Boolean get() = isLlvmpipe(gpuType)
    override var softwareRasterizer = false
        private set

    /** Lets fragment shaders index uTextures directly instead of expanding a switch at each sample. */
    var samplerIndexingExtension: String? = null
        private set

    /** The improved transparency pass in one of its geometry stages: blending, the depth function and mask and the depth bias stay as the pass set them (rendering/shaders-core 9) */
    var transparency: OpenGlTransparencyTargets? = null
    override val primitives = PrimitiveTypes.set(PrimitiveTypes.POINT, PrimitiveTypes.LINE, PrimitiveTypes.TRIANGLE, PrimitiveTypes.TRIANGLE_STRIP)

    var blendingSource = BlendingFunctions.ONE
        private set
    var blendingDestination = BlendingFunctions.ZERO
        private set


    var boundVao = -1
    var boundBuffer = Int2IntOpenHashMap(3).apply { defaultReturnValue(-1) }

    var boundTexture = -1
    var activeTextureUnit = -1
        private set
    val bufferNames = GlNamePool { gl { glGenBuffers(it) } }
    val textureNames = GlNamePool { gl { glGenTextures(it) } }
    val vertexArrayNames = GlNamePool { gl { glGenVertexArrays(it) } }
    lateinit var arrayStorage: OpenGlArrayStorage
    val layerRevisions = LayerRevisions()
    var nextUniformBufferIndex = 0
    private val freeUniformBindings = TreeSet<Int>()
    override val textureUnits = TextureUnits(reservePicture = true)

    /** Framebuffer and post textures bind to the 2D target of the first units for their draw, texture arrays only keep the 2D array target bound */
    val framebufferTextureIndex = 0

    override var framebuffer: Framebuffer? = null
        set(value) {
            if (value == field) {
                return
            }
            if (value == null) {
                gl { glBindFramebuffer(GL_FRAMEBUFFER, 0) }
                viewport = context.window.framebufferSize
            } else {
                check(value is OpenGlFramebuffer) { "Can not use non OpenGL framebuffer!" }
                value.bind()
            }
            field = value
        }

    private var debugMessages: GlDebugMessages? = null

    override fun init() {
        if (thread != null) throw IllegalStateException("Already initialized!")
        thread = Thread.currentThread()
        GL.createCapabilities()
        arrayStorage = OpenGlArrayStorage(this)

        this.vendorString = gl { glGetString(GL_VENDOR) } ?: "UNKNOWN"

        vendor = OpenGlVendor.of(vendorString.lowercase())
        if (context.profile.advanced.preferQuads) {
            if (DriverHacks.USE_QUADS_OVER_TRIANGLE in vendor.hacks) {
                primitives += PrimitiveTypes.QUAD
            } else {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "You requested to prefer GL_QUADS over GL_TRIANGLES, but your driver does not support it. Disabling..." }
            }
        }

        this.version = gl { glGetString(GL_VERSION) } ?: "UNKNOWN"
        textureUnits.limit = gl { glGetInteger(GL_MAX_TEXTURE_IMAGE_UNITS) }
        uniformBufferAlignment = gl { glGetInteger(GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT) }.coerceAtLeast(1)
        this.gpuType = gl { glGetString(GL_RENDERER) } ?: "UNKNOWN"
        softwareRasterizer = OpenGlProgramCache.software(gpuType)
        this.extensions = gl { (0 until glGetInteger(GL_NUM_EXTENSIONS)).mapNotNull { glGetStringi(GL_EXTENSIONS, it) } }
        val extensions = this.extensions.toSet()
        samplerIndexingExtension = samplerIndexingExtension(gpuType, extensions)
        features = GpuDeviceFeatures(
            wireframeFillMode = true,
            shaderDrawParameters = "GL_ARB_shader_draw_parameters" in extensions,
            multiDrawIndirect = "GL_ARB_multi_draw_indirect" in extensions,
            drawIndirect = "GL_ARB_draw_indirect" in extensions,
            nonZeroFirstInstance = "GL_ARB_base_instance" in extensions,
            persistentMapping = "GL_ARB_buffer_storage" in extensions,
        )

        val capabilities = GL.getCapabilities()
        if (capabilities.OpenGL45 || capabilities.GL_ARB_clip_control) {
            gl { GL45.glClipControl(GL20.GL_LOWER_LEFT, GL45.GL_ZERO_TO_ONE) }
            zeroToOneDepth = true
        }
        if (capabilities.OpenGL46 || capabilities.GL_ARB_texture_filter_anisotropic || capabilities.GL_EXT_texture_filter_anisotropic) {
            maxAnisotropy = gl { glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT) }.coerceAtLeast(1.0f)
        }
        gl { glClearDepth(0.0) }
        gl { glEnable(GL32.GL_TEXTURE_CUBE_MAP_SEAMLESS) }
        gl { glEnable(GL32.GL_PROGRAM_POINT_SIZE) }

        if (OpenGlOptions.DEBUG_OUTPUT || GlDebugMessages.enabled(if (GameOptionsManager.enabled) GameOptionsManager.options.glDebugVerbosity.value else 0, capabilities.OpenGL43 || capabilities.GL_KHR_debug)) {
            gl { glEnable(GL_DEBUG_OUTPUT) }
            val capacity = gl { glGetInteger(GL_MAX_DEBUG_LOGGED_MESSAGES) }.coerceAtLeast(1)
            val log = DriverDebugLog(capacity)
            debugMessages = GlDebugMessages(capacity) { add ->
                log.poll { source, type, id, severity, message ->
                    add(source, type, id, severity, message)
                    Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "OpenGL error: source=$source, type=$type, id=$id, severity=$severity, message=$message" }
                }
            }
            GlDebugMessages.active = debugMessages
        }
        programs.init(if (RenderingOptions.programCache) RunConfiguration.home / "cache" / "programs" else null)
        active = true
    }

    override fun destroy() {
        programs.destroy()
        active = false
    }

    override fun pollDebugMessages() {
        debugMessages?.poll()
    }

    override fun frameDebugMessages(nanos: Long) {
        debugMessages?.frame(nanos)
    }

    override fun enable(capability: RenderingCapabilities) {
        this[capability] = true
    }

    override fun disable(capability: RenderingCapabilities) {
        this[capability] = false
    }

    override fun set(capability: RenderingCapabilities, status: Boolean) {
        if (transparency != null && capability != RenderingCapabilities.FACE_CULLING) return
        val enabled = capability in capabilities
        if (enabled == status) {
            return
        }

        val glCapability = capability.gl

        if (status) {
            gl { glEnable(glCapability) }
            capabilities += capability
        } else {
            gl { glDisable(glCapability) }
            capabilities -= capability
        }
    }

    override fun get(capability: RenderingCapabilities): Boolean {
        return capability in capabilities
    }

    override fun set(source: BlendingFunctions, destination: BlendingFunctions) {
        if (transparency != null) return
        if (blendingDestination == destination && blendingSource == source) {
            return
        }
        blendingSource = source
        blendingDestination = destination
        gl { glBlendFunc(source.gl, destination.gl) }
    }

    private var sourceRGB: BlendingFunctions = BlendingFunctions.ONE
    private var destinationRGB: BlendingFunctions = BlendingFunctions.ONE
    private var sourceAlpha: BlendingFunctions = BlendingFunctions.ONE
    private var destinationAlpha: BlendingFunctions = BlendingFunctions.ONE

    override fun setBlendFunction(sourceRGB: BlendingFunctions, destinationRGB: BlendingFunctions, sourceAlpha: BlendingFunctions, destinationAlpha: BlendingFunctions) {
        if (transparency != null) return
        if (this.sourceRGB == sourceRGB && this.destinationRGB == destinationRGB && this.sourceAlpha == sourceAlpha && this.destinationAlpha == destinationAlpha) {
            return
        }
        gl { glBlendFuncSeparate(sourceRGB.gl, destinationRGB.gl, sourceAlpha.gl, destinationAlpha.gl) }
        this.sourceRGB = sourceRGB
        this.destinationRGB = destinationRGB
        this.sourceAlpha = sourceAlpha
        this.destinationAlpha = destinationAlpha
    }

    override var depth: DepthFunctions = DepthFunctions.LESS
        set(value) {
            if (field == value || transparency != null) {
                return
            }
            gl { glDepthFunc(value.gl) }
            field = value
        }

    override var depthMask: Boolean = true
        set(value) {
            if (field == value || transparency != null) {
                return
            }
            gl { glDepthMask(value) }
            field = value
        }

    override var polygonMode: PolygonModes = PolygonModes.FILL
        set(value) {
            if (field == value) {
                return
            }
            gl { glPolygonMode(FaceTypes.FRONT_AND_BACK.gl, value.gl) }
            field = value
        }

    override lateinit var vendorString: String
        private set
    override val maxTextureSize: Int by lazy { gl { glGetInteger(GL_MAX_TEXTURE_SIZE) } }
    override val maxSingleAllocationBytes = Long.MAX_VALUE // OpenGL reports no single allocation limit
    override var extensions: List<String> = emptyList()
        private set
    override var maxAnisotropy = 1.0f
        private set
    override val anisotropyQuirk: Boolean get() = maxAnisotropy <= 1.0f || (this::vendor.isInitialized && DriverHacks.ANISOTROPY_QUIRK in vendor.hacks)
    private var terrainSampler = -1
    private var terrainAnisotropy = 1.0f

    override fun terrainSampler(units: Collection<Int>, anisotropy: Float?) {
        if (anisotropy == null) {
            for (unit in units) gl { GL33.glBindSampler(unit, 0) }
            return
        }
        if (terrainSampler < 0) {
            terrainSampler = gl { GL33.glGenSamplers() }
            gl { GL33.glSamplerParameteri(terrainSampler, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR) }
            gl { GL33.glSamplerParameteri(terrainSampler, GL_TEXTURE_MAG_FILTER, GL_LINEAR) }
            gl { GL33.glSamplerParameteri(terrainSampler, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE) }
            gl { GL33.glSamplerParameteri(terrainSampler, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE) }
            terrainAnisotropy = 1.0f
        }
        val samples = anisotropy.coerceIn(1.0f, maxAnisotropy)
        if (samples != terrainAnisotropy) {
            gl { GL33.glSamplerParameterf(terrainSampler, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, samples) }
            terrainAnisotropy = samples
        }
        for (unit in units) gl { GL33.glBindSampler(unit, terrainSampler) }
    }
    override lateinit var version: String
        private set
    override lateinit var gpuType: String
        private set
    private var features = GpuDeviceFeatures()
    override val deviceFeatures get() = features

    override fun readPixels(start: Vec2i, size: Vec2i): TextureBuffer {
        val buffer = RGBA8Buffer(size)
        gl { glReadPixels(start.x, start.y, size.x, size.y, GL_RGBA, GL_UNSIGNED_BYTE, buffer.data) }
        return buffer
    }

    override fun readPixelsAsync(start: Vec2i, size: Vec2i) = readback(size) {
        glReadPixels(start.x, start.y, size.x, size.y, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
    }

    override fun readColorAsync(source: Framebuffer): RenderSystem.Readback {
        check(source.state == FramebufferState.COMPLETE) { "Framebuffer is incomplete: ${source.state}" }
        val texture = checkNotNull((source as OpenGlFramebuffer).texture) { "Framebuffer has no color texture" }
        check(!texture.array) { "Expected a 2D color texture" }
        activeTexture(framebufferTextureIndex)
        texture.bind()
        return readback(texture.size) { glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L) }
    }

    override fun blitColor(source: Framebuffer, target: Framebuffer?) {
        framebuffer = target
        val read = source as OpenGlFramebuffer
        val dest = target as OpenGlFramebuffer?
        val size = dest?.size ?: context.window.framebufferSize
        gl {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read.id)
            try {
                glBlitFramebuffer(0, 0, read.size.x, read.size.y, 0, 0, size.x, size.y, GL_COLOR_BUFFER_BIT, GL_NEAREST)
            } finally {
                glBindFramebuffer(GL_READ_FRAMEBUFFER, dest?.id ?: 0)
            }
        }
    }

    private inline fun readback(size: Vec2i, copy: () -> Unit): RenderSystem.Readback {
        val bytes = size.x.toLong() * size.y * 4L
        val buffer = gl { glGenBuffers() }
        var sync = 0L
        try {
            gl {
                glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, buffer)
                try {
                    glBufferData(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, bytes, org.lwjgl.opengl.GL15.GL_STREAM_READ)
                    copy()
                } finally {
                    glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, 0)
                }
            }
            sync = gl { GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0) }
            gl { glFlush() }
        } catch (error: Throwable) {
            val cleanup = Cleanup(error)
            cleanup.step { gl { glDeleteBuffers(buffer) } }
            cleanup.step { if (sync != 0L) gl { GL32.glDeleteSync(sync) } }
            cleanup.finish()
            throw error
        }
        return OpenGlReadback(
            size = size,
            sync = sync,
            buffer = buffer,
            waitSync = { fence -> gl { GL32.glClientWaitSync(fence, 0, 0) } },
            readPixels = { result ->
                gl {
                    glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, buffer)
                    try {
                        val mapped = glMapBufferRange(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, 0, bytes, GL_MAP_READ_BIT)
                        check(mapped != null) { "Could not map the pixel pack buffer" }
                        result.data.clear()
                        result.data.put(mapped)
                        result.data.rewind()
                        glUnmapBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER)
                    } finally {
                        glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, 0)
                    }
                }
            },
            deleteSync = { fence -> gl { GL32.glDeleteSync(fence) } },
            deleteBuffer = { handle -> gl { glDeleteBuffers(handle) } },
        )
    }

    override fun createVertexBuffer(struct: MeshStruct, data: FloatBuffer, primitive: PrimitiveTypes, index: IntBuffer?, reused: Boolean): OpenGlVertexBuffer {
        val buffer = FloatOpenGlBuffer(this, data, !reused)
        val index = index?.let { OpenGlIndexBuffer(this, it, !reused) }
        return OpenGlVertexBuffer(this, primitive, struct, buffer, index)
    }

    override fun createFloatTable() = OpenGlFloatTable(this)

    override fun createTransparencyTargets() = OpenGlTransparencyTargets(this)

    override fun createWaterMaskTarget() = OpenGlWaterMaskTarget(this)

    private val arena = OpenGlTexelArena(this)

    override val texelsGrowing get() = arena.growing

    override fun createTexelBuffer(data: IntBuffer, shared: Boolean) = if (shared) OpenGlArenaTexelBuffer(this, arena, data) else OpenGlTexelBuffer(this, data)

    fun bindBuffer(target: Int, buffer: Int) {
        if (boundBuffer[target] == buffer) return
        gl { glBindBuffer(target, buffer) }
        boundBuffer.put(target, buffer)
    }

    /** The buffer that is bound to [target] */
    fun bound(target: Int) = boundBuffer[target].takeIf { it >= 0 } ?: gl {
        glGetInteger(when (target) {
            GL_ARRAY_BUFFER -> GL_ARRAY_BUFFER_BINDING
            GL_UNIFORM_BUFFER -> GL_UNIFORM_BUFFER_BINDING
            else -> target // of a texture buffer it has no other name
        })
    }.also { boundBuffer.put(target, it) }

    /** Runs [action], after which the buffer the caller had bound to [target] is bound again */
    inline fun <T> keepBuffer(target: Int, action: () -> T): T {
        val previous = bound(target)
        try {
            return action()
        } finally {
            bindBuffer(target, previous)
        }
    }

    private val staging by lazy { memAllocInt(RenderSystem.UPLOAD_INTS) }

    /** Uploads [data] from its position to its limit to [offset] bytes of the buffer bound to [target], [RenderSystem.UPLOAD_INTS] at a time */
    fun bufferSubData(target: Int, offset: Long, data: IntBuffer) {
        val first = data.position()
        var position = first
        while (position < data.limit()) {
            val ints = minOf(RenderSystem.UPLOAD_INTS, data.limit() - position)
            val address = if (data.isDirect) memAddress0(data) + position.toLong() * Int.SIZE_BYTES else memAddress0(staging.clear().put(data.array(), data.arrayOffset() + position, ints))
            gl { nglBufferSubData(target, offset + (position - first).toLong() * Int.SIZE_BYTES, ints.toLong() * Int.SIZE_BYTES, address) }
            position += ints
        }
    }

    fun takeUniformBinding() = freeUniformBindings.pollFirst() ?: nextUniformBufferIndex++

    /** Binding points of unloaded uniform buffers are given to the next ones */
    fun releaseUniformBinding(index: Int) {
        freeUniformBindings += index
    }

    override var uniformBufferAlignment = 256
        private set
    private var quadVao = -1
    private var quadIndex = -1
    private var quadCapacity = 0

    fun activeTexture(unit: Int) {
        if (unit == activeTextureUnit) return
        gl { glActiveTexture(GL_TEXTURE0 + unit) }
        activeTextureUnit = unit
    }

    override fun drawQuads(quads: Int) {
        if (quads <= 0) return
        quadIndices(quads)
        gl { glDrawElements(GL_TRIANGLES, quads * 6, GL_UNSIGNED_INT, 0L) }
    }

    /** Binds the vertex array whose index buffer holds the corners of at least [quads] quads */
    private fun quadIndices(quads: Int) {
        if (quadVao < 0) quadVao = gl { glGenVertexArrays() }
        var bound = boundVao == quadVao
        if (!bound) {
            gl { glBindVertexArray(quadVao) }
            boundVao = quadVao
        }
        if (quadIndex < 0) quadIndex = gl { glGenBuffers() }.also { bound = false }
        if (!bound || boundBuffer[GL_ELEMENT_ARRAY_BUFFER] != quadIndex) {
            gl { glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, quadIndex) }
            boundBuffer.put(GL_ELEMENT_ARRAY_BUFFER, quadIndex)
        }
        if (quads > quadCapacity) {
            quadCapacity = maxOf(quads, quadCapacity * 2, 1024)
            gl { glBufferData(GL_ELEMENT_ARRAY_BUFFER, IndexUtil.quads(quadCapacity), GL_STATIC_DRAW) }
        }
    }

    /** Draws [count] vertices without vertex attributes as [mode] */
    fun drawArrays(mode: Int, count: Int) {
        quadIndices(1)
        gl { glDrawArrays(mode, 0, count) }
    }

    private val multiDraw by lazy { MultiDraw() }

    override fun drawQuads(quads: IntArray, count: Int) {
        require(count <= RenderSystem.MAX_DRAWS) { "Too many draws: $count" }
        var max = 0
        for (index in 0 until count) max = maxOf(max, quads[index])
        if (max <= 0) return
        quadIndices(max)
        val draw = multiDraw
        draw.counts.clear()
        for (index in 0 until count) draw.counts.put(quads[index] * 6)
        draw.counts.flip()
        draw.indices.limit(count)
        draw.vertices.limit(count)
        gl { GL32.glMultiDrawElementsBaseVertex(GL_TRIANGLES, draw.counts, GL_UNSIGNED_INT, draw.indices, draw.vertices) }
    }

    private class MultiDraw {
        val counts: IntBuffer = memAllocInt(RenderSystem.MAX_DRAWS)
        val indices: PointerBuffer = memAllocPointer(RenderSystem.MAX_DRAWS).apply { for (index in 0 until RenderSystem.MAX_DRAWS) put(index, 0L) }
        val vertices: IntBuffer = memAllocInt(RenderSystem.MAX_DRAWS).apply { for (index in 0 until RenderSystem.MAX_DRAWS) put(index, index shl RenderSystem.DRAW_SHIFT) }
    }

    override fun createFloatUniformBuffer(data: FloatBuffer): FloatOpenGlUniformBuffer {
        return FloatOpenGlUniformBuffer(this, takeUniformBinding(), data)
    }

    override fun createFramebuffer(size: Vec2i, scale: Float, texture: TextureModes?, depth: DepthModes?, stencil: StencilModes?, depthTexture: Boolean, sharedColor: Framebuffer?): OpenGlFramebuffer {
        return OpenGlFramebuffer(this, size, scale, texture, depth, stencil, depthTexture, sharedColor)
    }

    override fun createQuery(type: QueryTypes) = OpenGlQuery(type)

    override fun createTextureManager() = OpenGlTextureManager(this)

    override var clearColor: RGBAColor = Colors.TRUE_BLACK.rgba()
        set(value) {
            if (value == field) {
                return
            }
            gl { glClearColor(value.redf, value.greenf, value.bluef, value.alphaf) }

            field = value
        }

    override fun clear(vararg buffers: IntegratedBufferTypes) {
        var bits = 0
        for (buffer in buffers) {
            bits = bits or buffer.gl
        }
        gl { glClear(bits) }
    }

    override fun flush() = gl { glFlush() }

    override fun prepareFrame() = arena.advance()

    override fun awaitSwap() {
        val fence = gl { GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0) }
        gl { GL32.glClientWaitSync(fence, GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 0L) }
        gl { GL32.glDeleteSync(fence) }
    }

    override fun getErrors(): List<OpenGlError> {
        val error = glGetError()

        if (error == GL_NO_ERROR) return emptyList()
        // opengl only supports single error
        return listOf(OpenGlError(error))
    }

    private var polygonOffsetFactor: Float = 0.0f
    private var polygonOffsetUnit: Float = 0.0f

    override val settings get() = RenderSettings(this[RenderingCapabilities.DEPTH_TEST], this[RenderingCapabilities.BLENDING], this[RenderingCapabilities.FACE_CULLING], this[RenderingCapabilities.POLYGON_OFFSET], depthMask, sourceRGB, destinationRGB, sourceAlpha, destinationAlpha, depth, clearColor, polygonOffsetFactor, polygonOffsetUnit)

    override fun polygonOffset(factor: Float, unit: Float) {
        if (transparency != null) return
        if (this.polygonOffsetFactor != factor || this.polygonOffsetUnit != unit) {
            gl { glPolygonOffset(factor, unit) }
            this.polygonOffsetFactor = factor
            this.polygonOffsetUnit = unit
        }
    }

    inline fun log(builder: () -> Any?) {
        if (!log) return
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "[OpenGL] ${builder.invoke()}" }
    }

    override var viewport: Vec2i = Vec2i.EMPTY
        set(value) {
            if (field == value) return
            field = value
            gl { glViewport(0, 0, viewport.x, viewport.y) }
        }

    companion object {
        fun isLlvmpipe(renderer: String) = "llvmpipe" in renderer.lowercase()

        const val GPU_SHADER5 = "GL_ARB_gpu_shader5"
        private const val NV_GPU_SHADER5 = "GL_NV_gpu_shader5"

        /**
         * NV_gpu_shader5 permits divergent indices. llvmpipe picks samplers per primitive
         * for our uniform or flat indices; other drivers need the switch.
         */
        fun samplerIndexingExtension(renderer: String, extensions: Set<String>): String? = when {
            NV_GPU_SHADER5 in extensions -> NV_GPU_SHADER5
            isLlvmpipe(renderer) && GPU_SHADER5 in extensions -> GPU_SHADER5
            else -> null
        }

        private val INITIALIZE = GL::class.java.getDeclaredMethod("initialize").apply { setUnsafeAccessible() }

        init {
            DefaultThreadPool += { INITIALIZE.invoke(null) }
        }

        inline fun <T> gl(runnable: () -> T): T {
            val context = Rendering.currentContext
            if (OpenGlOptions.ASSERT_THREAD && context == null) {
                throw IllegalStateException("No open gl context!")
            }
            if (OpenGlOptions.ASSERT_BEFORE) {
                val error = glGetError()
                if (error != GL_NO_ERROR) throw OpenGlException(OpenGlError(error))
            }
            val profiler = context?.profiler
            val result = profiler("gl") { runnable.invoke() }
            if (OpenGlOptions.ASSERT_AFTER) {
                val error = glGetError()
                if (error != GL_NO_ERROR) throw OpenGlException(OpenGlError(error))
            }
            return result
        }
    }
}
