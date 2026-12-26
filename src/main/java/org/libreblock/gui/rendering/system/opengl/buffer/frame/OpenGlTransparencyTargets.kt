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

package org.libreblock.gui.rendering.system.opengl.buffer.frame

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.buffer.frame.WaterMaskTarget
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.depth.OpenGlDepthAttachment
import org.libreblock.gui.rendering.system.opengl.shader.OpenGlNativeShader
import org.lwjgl.opengl.GL33.*

/**
 * The improved transparency targets sharing the depth attachment of the world framebuffer:
 * depth bounds (RGBA 32-bit float), culled depth bounds and the eight transmittance bins as texture arrays on their own units, the accumulation (RGBA 16-bit float),
 * and the cloud target (RGBA 8-bit with its own 32-bit float depth).
 */
class OpenGlTransparencyTargets(private val system: OpenGlRenderSystem) : TransparencyTargets {
    init {
        // A failed constructor could not release a partial set of units.
        val free = system.textureUnits.limit - system.textureUnits.used
        check(free >= 4) { "Improved transparency needs four free texture units, only $free available" }
    }

    internal val boundsUnit = system.textureUnits.allocate()
    internal val binsUnit = system.textureUnits.allocate()
    override val cloudUnit = system.textureUnits.allocate()
    override val cloudDepthUnit = system.textureUnits.allocate()
    private val blitShader = system.shader.create(libreblock("transparency/blit")) { FullScreenShader(it) }
    private val cullShader = system.shader.create(libreblock("transparency/cull")) { FullScreenShader(it) }
    private val compositeShader = system.shader.create(libreblock("transparency/composite")) { FullScreenShader(it) }
    private val cloudShader = system.shader.create(libreblock("transparency/clouds")) { FullScreenShader(it) }
    private val shaders = listOf(blitShader, cullShader, compositeShader, cloudShader)
    private var stale = true
    private var vao = -1
    private var size = Vec2i.EMPTY
    private var depth = -1
    private var depthAsTexture = false
    private var bounds = -1
    private var culled = -1
    private var bins = -1
    private var accumulation = -1
    private var cloud = -1
    private var cloudDepth = -1
    private var boundsFbo = -1
    private var culledFbo = -1
    private var binsFbo = -1
    private var accumulationFbo = -1
    private var cloudFbo = -1
    private var viewport = Vec2i.EMPTY
    private var depthTerms = FloatArray(3)
    override var stage = 0
        private set

    init {
        cloudShader.native.optionalUniforms = true
    }

    private class FullScreenShader(native: NativeShader) : Shader(native) {
        override val separate get() = true
    }

    /** The full-screen shaders the next [ready] loads or reloads */
    fun changedShaders(): List<NativeShader> = if (stale) shaders.map { it.native } else emptyList()

    /** A pack can break any of the full-screen shaders */
    override fun ready(): Boolean {
        if (system.shader.stagesFailed) return false
        if (!stale) return true
        for (shader in shaders) { // also those behind a broken one, else the next try compiles them again
            try {
                if (shader.native.loaded) shader.reload() else shader.load()
            } catch (error: Exception) {
                system.shader.failStages(shader.native, error)
            }
        }
        stale = system.shader.stagesFailed
        return !stale
    }

    override fun reload() {
        stale = true
    }

    /** A texture of the target size; arrays are made on their own [unit], so no texture array of uTextures is unbound */
    private fun create(target: Int, internal: Int, layers: Int, unit: Int = 0, format: Int = GL_RGBA): Int {
        val texture = gl { glGenTextures() }
        system.activeTexture(unit)
        gl { glBindTexture(target, texture) }
        if (target == GL_TEXTURE_2D_ARRAY) {
            gl { glTexImage3D(target, 0, internal, size.x, size.y, layers, 0, format, GL_FLOAT, 0L) }
        } else {
            gl { glTexImage2D(target, 0, internal, size.x, size.y, 0, format, GL_FLOAT, 0L) }
        }
        gl { glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_NEAREST) }
        gl { glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_NEAREST) }
        gl { glTexParameteri(target, GL_TEXTURE_MAX_LEVEL, 0) }
        gl { glBindTexture(target, 0) }
        system.boundTexture = -1
        return texture
    }

    private fun framebuffer(vararg colors: Pair<Int, Int>, depthTexture: Int = -1): Int {
        val fbo = gl { glGenFramebuffers() }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, fbo) }
        for ((index, color) in colors.withIndex()) {
            if (color.second < 0) gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + index, GL_TEXTURE_2D, color.first, 0) } else gl { glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + index, color.first, 0, color.second) }
        }
        gl { glDrawBuffers(IntArray(colors.size) { GL_COLOR_ATTACHMENT0 + it }) }
        if (depthTexture >= 0) {
            gl { glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, depthTexture, 0, 0) }
        } else if (depthAsTexture) {
            gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth, 0) }
        } else {
            gl { glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth) }
        }
        val status = gl { glCheckFramebufferStatus(GL_FRAMEBUFFER) }
        check(status == GL_FRAMEBUFFER_COMPLETE) { "Transparency target is incomplete: $status" }
        return fbo
    }

    private fun prepare(framebuffer: Framebuffer) {
        if (vao < 0) {
            vao = gl { glGenVertexArrays() }
        }
        val attachment = framebuffer.depth as OpenGlDepthAttachment
        val depth = attachment.id
        if (depth == this.depth && depthAsTexture == attachment.asTexture && framebuffer.size == size) return
        delete()
        this.depth = depth
        this.depthAsTexture = attachment.asTexture
        size = framebuffer.size
        bounds = create(GL_TEXTURE_2D, GL_RGBA32F, 1)
        culled = create(GL_TEXTURE_2D_ARRAY, GL_RGBA32F, 1, boundsUnit)
        bins = create(GL_TEXTURE_2D_ARRAY, GL_RGBA16F, 2, binsUnit)
        accumulation = create(GL_TEXTURE_2D, GL_RGBA16F, 1)
        cloud = create(GL_TEXTURE_2D_ARRAY, GL_RGBA8, 1, cloudUnit)
        cloudDepth = create(GL_TEXTURE_2D_ARRAY, GL_DEPTH_COMPONENT32F, 1, cloudDepthUnit, GL_DEPTH_COMPONENT)
        boundsFbo = framebuffer(bounds to -1)
        culledFbo = framebuffer(culled to 0)
        binsFbo = framebuffer(bins to 0, bins to 1)
        accumulationFbo = framebuffer(accumulation to -1)
        cloudFbo = framebuffer(cloud to 0, depthTexture = cloudDepth)
    }

    private fun bind(fbo: Int) {
        gl { glBindFramebuffer(GL_FRAMEBUFFER, fbo) }
        system.viewport = viewport
    }

    private fun clear(fbo: Int, buffers: Int, value: FloatArray) {
        bind(fbo)
        for (buffer in 0 until buffers) gl { glClearBufferfv(GL_COLOR, buffer, value) }
    }

    private fun bindTexture(unit: Int, target: Int, texture: Int) {
        system.activeTexture(unit)
        gl { glBindTexture(target, texture) }
        system.boundTexture = -1
    }

    /** Blending, depth and depth bias of the geometry stages, kept while [stage] draws */
    private fun stage(stage: Int, equation: Int) {
        this.stage = 0
        system.transparency = null
        system.set(GEOMETRY)
        gl { glBlendEquation(equation) }
        this.stage = stage
        system.transparency = this
    }

    private fun leave() {
        stage = 0
        system.transparency = null
        gl { glBlendEquation(GL_FUNC_ADD) }
    }

    /** The defines of the shader variants of [stage] (1 to 3) */
    fun defines(stage: Int) = ImprovedTransparency.defines(stage - 1, boundsUnit, binsUnit)

    /** Sets the uniforms of the pass on [program], the bound variant of a shader for the current stage */
    fun uniforms(program: OpenGlNativeShader) = program.transparency(depthTerms, boundsUnit, binsUnit)

    private fun drawFullScreen(shader: Shader, uniforms: NativeShader.() -> Unit) {
        try {
            shader.use()
            shader.native.uniforms()
        } catch (error: Exception) { // it links, but not with these uniforms
            if (!system.shader.stagesFailed) system.shader.failStages(shader.native, error)
            return
        }
        system.polygonMode = PolygonModes.FILL
        gl { glBindVertexArray(vao) }
        system.boundVao = vao
        gl { glDrawArrays(GL_TRIANGLES, 0, 3) }
    }

    override fun clouds(framebuffer: Framebuffer) {
        prepare(framebuffer)
        viewport = system.viewport
        bindTexture(cloudUnit, GL_TEXTURE_2D_ARRAY, 0)
        bindTexture(cloudDepthUnit, GL_TEXTURE_2D_ARRAY, 0)
        bind(cloudFbo)
        gl { glColorMask(true, true, true, true) }
        system.depthMask = true
        gl { glClearBufferfv(GL_COLOR, 0, ZERO) }
        gl { glClearBufferfv(GL_DEPTH, 0, floatArrayOf(0.0f)) }
    }

    override fun finishClouds(framebuffer: Framebuffer) {
        (framebuffer as OpenGlFramebuffer).bind()
        bindTexture(cloudUnit, GL_TEXTURE_2D_ARRAY, cloud)
        bindTexture(cloudDepthUnit, GL_TEXTURE_2D_ARRAY, cloudDepth)
    }

    override fun drawClouds() {
        drawFullScreen(cloudShader) {
            setUInt("uCloudColor", cloudUnit)
            setUInt("uCloudDepth", cloudDepthUnit)
            setTexture("uTextures[$cloudUnit]", cloudUnit)
            setTexture("uTextures[$cloudDepthUnit]", cloudDepthUnit)
        }
    }

    override fun bounds(framebuffer: Framebuffer, depth: FloatArray) {
        prepare(framebuffer)
        viewport = system.viewport
        depthTerms = depth
        gl { glColorMask(true, true, true, true) }
        clear(binsFbo, 2, ZERO)
        clear(accumulationFbo, 1, ZERO)
        clear(boundsFbo, 1, floatArrayOf(-Float.MAX_VALUE, 0.0f, 0.0f, 0.0f))
        bindTexture(boundsUnit, GL_TEXTURE_2D_ARRAY, culled)
        bindTexture(binsUnit, GL_TEXTURE_2D_ARRAY, bins)
        stage(1, GL_MAX)
    }

    override fun cull() {
        leave()
        bind(culledFbo)
        bindTexture(0, GL_TEXTURE_2D, bounds)
        system.set(RenderSettings(depthTest = false, depthMask = false, blending = false))
        drawFullScreen(blitShader) {
            setTexture("uBounds", 0)
        }
        system.set(RenderSettings(depth = DepthFunctions.GREATER_OR_EQUAL, depthMask = true, blending = false))
        drawFullScreen(cullShader) {
            setTexture("uBounds", 0)
            setVec3f("uOitDepth", Vec3f(depthTerms[0], depthTerms[1], depthTerms[2]))
        }
        bindTexture(0, GL_TEXTURE_2D, 0)
    }

    override fun transmittance() {
        bind(binsFbo)
        bindTexture(binsUnit, GL_TEXTURE_2D_ARRAY, 0)
        stage(2, GL_FUNC_ADD)
    }

    override fun accumulate() {
        leave()
        bind(accumulationFbo)
        bindTexture(binsUnit, GL_TEXTURE_2D_ARRAY, bins)
        stage(3, GL_FUNC_ADD)
    }

    override fun composite(framebuffer: Framebuffer) {
        leave()
        (framebuffer as OpenGlFramebuffer).bind()
        system.set(COMPOSITE)
        bindTexture(0, GL_TEXTURE_2D, accumulation)
        drawFullScreen(compositeShader) {
            setTexture("uAccumulation", 0)
            setTexture("uBins", binsUnit)
            setTexture("uBounds", boundsUnit)
        }
        bindTexture(0, GL_TEXTURE_2D, 0)
        system.reset()
    }

    private fun delete() {
        if (bounds < 0) return
        gl { glDeleteFramebuffers(intArrayOf(boundsFbo, culledFbo, binsFbo, accumulationFbo, cloudFbo)) }
        gl { glDeleteTextures(intArrayOf(bounds, culled, bins, accumulation, cloud, cloudDepth)) }
        bounds = -1
        depth = -1
        size = Vec2i.EMPTY
    }

    override fun free() = delete()

    override fun unload() {
        system.shader.cancelStages()
        if (system.transparency === this) leave()
        delete()
        if (vao >= 0) {
            gl { glDeleteVertexArrays(vao) }
            if (system.boundVao == vao) system.boundVao = -1
            vao = -1
        }
        for (shader in shaders) if (shader.native.loaded) shader.unload()
        system.textureUnits.release(boundsUnit)
        system.textureUnits.release(binsUnit)
        system.textureUnits.release(cloudUnit)
        system.textureUnits.release(cloudDepthUnit)
    }

    companion object {
        private val ZERO = FloatArray(4)
        internal val GEOMETRY = RenderSettings(
            depth = DepthFunctions.GREATER_OR_EQUAL, depthMask = false, blending = true,
            sourceRGB = BlendingFunctions.ONE, destinationRGB = BlendingFunctions.ONE,
            sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE,
        )
        internal val COMPOSITE = RenderSettings(
            depth = DepthFunctions.ALWAYS, depthMask = true, blending = true,
            sourceRGB = BlendingFunctions.ONE, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
        )
    }
}

/** The water mask target: a single-layer R32F texture array shared by its FBO, cleared to -1 and written with MAX blending. */
class OpenGlWaterMaskTarget(private val system: OpenGlRenderSystem) : WaterMaskTarget {
    override val unit = system.textureUnits.allocate()
    private var texture = -1; private var fbo = -1; private var size = Vec2i.EMPTY

    private fun prepare(framebuffer: Framebuffer) {
        if (fbo >= 0 && size == framebuffer.size) return
        delete()
        size = framebuffer.size
        texture = gl { glGenTextures() }
        system.activeTexture(unit)
        gl {
            glBindTexture(GL_TEXTURE_2D_ARRAY, texture)
            glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_R32F, size.x, size.y, 1, 0, GL_RED, GL_FLOAT, 0L)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, 0)
            glBindTexture(GL_TEXTURE_2D_ARRAY, 0)
        }
        system.boundTexture = -1
        fbo = gl { glGenFramebuffers() }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, fbo); glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, texture, 0, 0); glDrawBuffers(intArrayOf(GL_COLOR_ATTACHMENT0)) }
        val status = gl { glCheckFramebufferStatus(GL_FRAMEBUFFER) }
        check(status == GL_FRAMEBUFFER_COMPLETE) { "Water mask target is incomplete: $status" }
    }

    override fun begin(framebuffer: Framebuffer) {
        prepare(framebuffer)
        gl {
            glBindFramebuffer(GL_FRAMEBUFFER, fbo)
            glColorMask(true, true, true, true)
            glClearBufferfv(GL_COLOR, 0, NEGATIVE_ONE)
            glEnable(GL_BLEND)
            glBlendEquation(GL_MAX)
        }
        system.viewport = Vec2i((size.x * framebuffer.scale).toInt().coerceAtLeast(1), (size.y * framebuffer.scale).toInt().coerceAtLeast(1))
    }

    override fun finish(framebuffer: Framebuffer) {
        gl { glBlendEquation(GL_FUNC_ADD) }
        (framebuffer as? OpenGlFramebuffer)?.bind()
        system.activeTexture(unit)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, texture) }
        system.boundTexture = -1
    }

    private fun delete() {
        if (fbo >= 0) gl { glDeleteFramebuffers(fbo) }
        if (texture >= 0) gl { glDeleteTextures(texture) }
        fbo = -1; texture = -1; size = Vec2i.EMPTY
    }

    override fun unload() { delete(); system.textureUnits.release(unit) }

    private companion object { val NEGATIVE_ONE = floatArrayOf(-1.0f, 0.0f, 0.0f, 0.0f) }
}
