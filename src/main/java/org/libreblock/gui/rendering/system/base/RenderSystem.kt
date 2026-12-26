/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.buffer.frame.WaterMaskTarget
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.query.QueryTypes
import org.libreblock.gui.rendering.system.base.query.RenderQuery
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.shader.ShaderManagement
import org.libreblock.gui.rendering.system.base.texture.FloatTable
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import java.nio.FloatBuffer
import java.nio.IntBuffer

interface RenderSystem {
    val shader: ShaderManagement
    val vendor: GPUVendor
    var framebuffer: Framebuffer?
    val primitives: Set<PrimitiveTypes>

    val active: Boolean
    val softwareRasterizer: Boolean get() = false

    /** Clip depth maps to [0, 1] (clip control) instead of [-1, +1]; both use reversed depth (near 1.0, far 0.0) */
    val zeroToOneDepth: Boolean get() = false

    fun init()
    fun destroy()

    fun reset() = set(RenderSettings.DEFAULT)

    fun reset(
        depthTest: Boolean = RenderSettings.DEFAULT.depthTest,
        blending: Boolean = RenderSettings.DEFAULT.blending,
        faceCulling: Boolean = RenderSettings.DEFAULT.faceCulling,
        polygonOffset: Boolean = RenderSettings.DEFAULT.polygonOffset,
        depthMask: Boolean = RenderSettings.DEFAULT.depthMask,
        sourceRGB: BlendingFunctions = RenderSettings.DEFAULT.sourceRGB,
        destinationRGB: BlendingFunctions = RenderSettings.DEFAULT.destinationRGB,
        sourceAlpha: BlendingFunctions = RenderSettings.DEFAULT.sourceAlpha,
        destinationAlpha: BlendingFunctions = RenderSettings.DEFAULT.destinationAlpha,
        depth: DepthFunctions = RenderSettings.DEFAULT.depth,
        clearColor: RGBAColor = RenderSettings.DEFAULT.clearColor,
        polygonOffsetFactor: Float = RenderSettings.DEFAULT.polygonOffsetFactor,
        polygonOffsetUnit: Float = RenderSettings.DEFAULT.polygonOffsetUnit,
    ) {
        setBlendFunction(sourceRGB, destinationRGB, sourceAlpha, destinationAlpha)
        this[RenderingCapabilities.DEPTH_TEST] = depthTest
        this[RenderingCapabilities.BLENDING] = blending
        this[RenderingCapabilities.FACE_CULLING] = faceCulling
        this[RenderingCapabilities.POLYGON_OFFSET] = polygonOffset
        this.depth = depth
        this.depthMask = depthMask
        this.clearColor = clearColor
        // shader = null
        polygonOffset(polygonOffsetFactor, polygonOffsetUnit)
    }

    fun set(settings: RenderSettings) {
        setBlendFunction(settings.sourceRGB, settings.destinationRGB, settings.sourceAlpha, settings.destinationAlpha)
        this[RenderingCapabilities.DEPTH_TEST] = settings.depthTest
        this[RenderingCapabilities.BLENDING] = settings.blending
        this[RenderingCapabilities.FACE_CULLING] = settings.faceCulling
        this[RenderingCapabilities.POLYGON_OFFSET] = settings.polygonOffset
        this.depth = settings.depth
        this.depthMask = settings.depthMask
        this.clearColor = settings.clearColor
        // shader = null
        polygonOffset(settings.polygonOffsetFactor, settings.polygonOffsetUnit)
    }

    fun enable(capability: RenderingCapabilities)
    fun disable(capability: RenderingCapabilities)
    operator fun set(capability: RenderingCapabilities, status: Boolean)
    operator fun get(capability: RenderingCapabilities): Boolean

    operator fun set(source: BlendingFunctions, destination: BlendingFunctions)

    fun setBlendFunction(sourceRGB: BlendingFunctions = BlendingFunctions.ONE, destinationRGB: BlendingFunctions = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha: BlendingFunctions = BlendingFunctions.ONE, destinationAlpha: BlendingFunctions = BlendingFunctions.ZERO)

    var depth: DepthFunctions
    var depthMask: Boolean

    /** The current pipeline state, for callers that temporarily change it and restore it afterwards. */
    val settings: RenderSettings
        get() = RenderSettings(
            depthTest = this[RenderingCapabilities.DEPTH_TEST],
            blending = this[RenderingCapabilities.BLENDING],
            faceCulling = this[RenderingCapabilities.FACE_CULLING],
            polygonOffset = this[RenderingCapabilities.POLYGON_OFFSET],
            depthMask = depthMask,
            depth = depth,
            clearColor = clearColor,
        )

    var polygonMode: PolygonModes


    val vendorString: String
    val maxTextureSize: Int get() = 16384
    val maxSingleAllocationBytes: Long
    val extensions: Collection<String> get() = emptyList()
    val textureUnits: TextureUnits
    val version: String
    val gpuType: String
    val deviceType: String get() = "OTHER"
    val deviceFeatures: GpuDeviceFeatures get() = GpuDeviceFeatures()

    /** Largest anisotropy the device filters with, 1 without anisotropic filtering */
    val maxAnisotropy: Float get() = 1.0f

    /** Whether the device is known to mishandle anisotropic filtering. */
    val anisotropyQuirk: Boolean get() = false

    /** Binds the terrain sampler of rendering/terrain rule 28 (clamp to edge, linear filtering between linear mipmaps, [anisotropy] samples) to the texture [units], or unbinds it when [anisotropy] is null */
    fun terrainSampler(units: Collection<Int>, anisotropy: Float?) = Unit

    var clearColor: RGBAColor

    var viewport: Vec2i

    fun readPixels(start: Vec2i, size: Vec2i): TextureBuffer

    interface Readback {
        val ready: Boolean
        fun take(): TextureBuffer

        /** Frees the readback resources without taking them; safe to call after [take] or more than once. */
        fun cancel() {}
    }

    /** Starts copying a region of the current target into a readback buffer; [Readback.ready] is polled on the render thread. */
    fun readPixelsAsync(start: Vec2i, size: Vec2i): Readback {
        val buffer = readPixels(start, size)
        return object : Readback {
            override val ready = true
            override fun take() = buffer
        }
    }

    fun readColorAsync(source: Framebuffer): Readback

    /** Copies the color attachment to [target], or presents it to the window if null. */
    fun blitColor(source: Framebuffer, target: Framebuffer?)

    fun createVertexBuffer(struct: MeshStruct, data: FloatBuffer, primitive: PrimitiveTypes, index: IntBuffer? = null, reused: Boolean = false): VertexBuffer

    fun createFloatUniformBuffer(data: FloatBuffer): FloatUniformBuffer

    /** A texel buffer of [data], four ints per texel; the buffer frees [data] once uploaded or dropped. [shared] buffers may share one texture (see [TexelBuffer.start]). */
    fun createTexelBuffer(data: IntBuffer, shared: Boolean = false): TexelBuffer

    /** Shared texel buffers have no room in the common texture for the next frames: each more would cost its draws a bind */
    val texelsGrowing: Boolean get() = false

    /** Byte alignment of uniform buffer ranges */
    val uniformBufferAlignment: Int get() = 256

    /** Draws [quads] quads without vertex attributes as the triangles (0, 1, 2) and (2, 3, 0) of their corners: the vertex shader reads quad × 4 + corner as its vertex index */
    fun drawQuads(quads: Int)

    /** Draws [count] (at most [MAX_DRAWS]) times [quads] quads like [drawQuads] in one call; the vertex index of draw i is i << [DRAW_SHIFT] plus quad × 4 + corner */
    fun drawQuads(quads: IntArray, count: Int) {
        for (index in 0 until count) drawQuads(quads[index])
    }

    fun createFramebuffer(size: Vec2i, scale: Float, texture: TextureModes? = null, depth: DepthModes? = null, stencil: StencilModes? = null, depthTexture: Boolean = false, sharedColor: Framebuffer? = null): Framebuffer

    fun createQuery(type: QueryTypes): RenderQuery

    fun createTextureManager(): TextureManager

    /** A float table for shaders, null when the system has none. */
    fun createFloatTable(): FloatTable? = null

    /** The targets of the improved transparency pass, null when the system has none. */
    fun createTransparencyTargets(): TransparencyTargets? = null

    /** The water mask target, null when the system has none. */
    fun createWaterMaskTarget(): WaterMaskTarget? = null

    fun clear(vararg buffers: IntegratedBufferTypes)

    fun flush() = Unit

    /** Before each frame: goes on with the work that is spread over frames */
    fun prepareFrame() = Unit

    /** Returns once the display took the last swapped frame, where the driver would wait for it in the next draw. */
    fun awaitSwap() = Unit

    /** Collects the driver's debug messages for crash reports. */
    fun pollDebugMessages() = Unit

    /** [pollDebugMessages] after a frame, only as often as it costs no frame time */
    fun frameDebugMessages(nanos: Long) = Unit

    @Deprecated("There should not be any errors, or they should directly crash the render system")
    fun getErrors(): List<RenderSystemError>


    fun polygonOffset(factor: Float, unit: Float)

    fun resetBlending() {
        disable(RenderingCapabilities.BLENDING)
        setBlendFunction(BlendingFunctions.ONE, BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, BlendingFunctions.ONE, BlendingFunctions.ZERO)
    }

    companion object {
        /** 4 KiB, below the size from which Mesa's glthread executes a buffer upload synchronously */
        const val UPLOAD_INTS = 1024

        const val MAX_DRAWS = 256
        const val DRAW_SHIFT = 20

        /** The most quads of one draw of [drawQuads] with several draws, so its vertex indices stay below 1 << [DRAW_SHIFT] */
        const val MAX_DRAW_QUADS = 1 shl (DRAW_SHIFT - 2)
    }
}
