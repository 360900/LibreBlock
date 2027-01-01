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

package org.libreblock.gui.rendering.system.dummy

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.*
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.query.QueryTypes
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.buffer.uniform.DummyFloatUniformBuffer
import org.libreblock.gui.rendering.system.dummy.query.DummyQuery
import org.libreblock.gui.rendering.system.dummy.shader.DummyShaderManagement
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import java.nio.FloatBuffer
import java.nio.IntBuffer

class DummyRenderSystem(
    val context: RenderContext,
) : RenderSystem {
    override val shader = DummyShaderManagement(this)
    override lateinit var vendor: GPUVendor
    override var framebuffer: Framebuffer? = null
    override val active: Boolean = true
    override val primitives = PrimitiveTypes.setOfAll()
    override val textureUnits = TextureUnits(reservePicture = true)
    val framebufferTextureIndex = 0

    override var viewport = Vec2i.EMPTY

    override fun init() {
        vendor = DummyVendor
    }

    override fun destroy() = Unit

    private val capabilities = BooleanArray(RenderingCapabilities.entries.size)

    override fun enable(capability: RenderingCapabilities) = set(capability, true)

    override fun disable(capability: RenderingCapabilities) = set(capability, false)

    override fun set(capability: RenderingCapabilities, status: Boolean) {
        capabilities[capability.ordinal] = status
    }

    override fun get(capability: RenderingCapabilities) = capabilities[capability.ordinal]

    private var sourceRGB = BlendingFunctions.ONE
    private var destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA
    private var sourceAlpha = BlendingFunctions.ONE
    private var destinationAlpha = BlendingFunctions.ZERO
    private var polygonOffsetFactor = 0.0f
    private var polygonOffsetUnit = 0.0f

    override fun set(source: BlendingFunctions, destination: BlendingFunctions) {
        sourceRGB = source
        destinationRGB = destination
    }

    override fun setBlendFunction(sourceRGB: BlendingFunctions, destinationRGB: BlendingFunctions, sourceAlpha: BlendingFunctions, destinationAlpha: BlendingFunctions) {
        this.sourceRGB = sourceRGB
        this.destinationRGB = destinationRGB
        this.sourceAlpha = sourceAlpha
        this.destinationAlpha = destinationAlpha
    }

    override var depth: DepthFunctions = DepthFunctions.NOT_EQUAL
    override var depthMask: Boolean = true

    override val settings get() = RenderSettings(
        depthTest = this[RenderingCapabilities.DEPTH_TEST],
        blending = this[RenderingCapabilities.BLENDING],
        faceCulling = this[RenderingCapabilities.FACE_CULLING],
        polygonOffset = this[RenderingCapabilities.POLYGON_OFFSET],
        depthMask = depthMask,
        sourceRGB = sourceRGB,
        destinationRGB = destinationRGB,
        sourceAlpha = sourceAlpha,
        destinationAlpha = destinationAlpha,
        depth = depth,
        clearColor = clearColor,
        polygonOffsetFactor = polygonOffsetFactor,
        polygonOffsetUnit = polygonOffsetUnit,
    )
    override var polygonMode: PolygonModes = PolygonModes.FILL
    override val vendorString: String = "Bixilon's hand made super gpu"
    override val maxSingleAllocationBytes: Long get() = 4L * maxTextureSize * maxTextureSize
    override val extensions: Collection<String> = listOf("GL_dummy_a", "GL_dummy_b")
    override val version: String = "dummy"
    override val gpuType: String = "dummy"
    override var clearColor = Colors.TRANSPARENT
    override var anisotropyQuirk = false

    override fun readPixels(start: Vec2i, size: Vec2i): TextureBuffer = org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer(size)

    override fun readColorAsync(source: Framebuffer) = readPixelsAsync(Vec2i.EMPTY, source.size)

    /** Copies made by [blitColor] */
    var blits = 0

    override fun blitColor(source: Framebuffer, target: Framebuffer?) {
        blits++
        framebuffer = target
    }

    var onDraw: ((VertexBuffer) -> Unit)? = null

    /** Called with every vertex buffer that is uploaded. */
    var onUpload: ((DummyVertexBuffer) -> Unit)? = null

    /** Called with every vertex buffer that is freed. */
    var onUnload: ((DummyVertexBuffer) -> Unit)? = null

    override fun createVertexBuffer(struct: MeshStruct, data: FloatBuffer, primitive: PrimitiveTypes, index: IntBuffer?, reused: Boolean): VertexBuffer {
        return DummyVertexBuffer(this, struct, data, index, primitive)
    }

    override fun createFloatUniformBuffer(data: FloatBuffer): FloatUniformBuffer {
        return DummyFloatUniformBuffer(data)
    }

    override var texelsGrowing = false

    override fun createTexelBuffer(data: IntBuffer, shared: Boolean) = DummyTexelBuffer(data)

    /** Quads drawn by [drawQuads] */
    var drawnQuads = 0L

    override fun drawQuads(quads: Int) {
        drawnQuads += quads
    }

    override fun createFramebuffer(size: Vec2i, scale: Float, texture: TextureModes?, depth: DepthModes?, stencil: StencilModes?, depthTexture: Boolean, sharedColor: Framebuffer?): Framebuffer {
        return DummyFramebuffer(size, scale, if (texture == TextureModes.GUI_PICTURE) textureUnits.picture else -1)
    }

    override fun createTextureManager(): TextureManager {
        return DummyTextureManager(context)
    }

    override fun createQuery(type: QueryTypes) = DummyQuery(type)

    var onClear: ((Array<out IntegratedBufferTypes>) -> Unit)? = null

    override fun clear(vararg buffers: IntegratedBufferTypes) {
        onClear?.invoke(buffers)
    }

    override fun getErrors(): List<RenderSystemError> = emptyList()

    override fun polygonOffset(factor: Float, unit: Float) {
        polygonOffsetFactor = factor
        polygonOffsetUnit = unit
    }

    companion object : RenderSystemFactory {

        override fun create(context: RenderContext) = DummyRenderSystem(context)
    }
}
