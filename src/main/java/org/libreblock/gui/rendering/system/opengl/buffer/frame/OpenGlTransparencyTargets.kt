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
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.depth.OpenGlDepthAttachment
import org.lwjgl.opengl.GL33.*

/**
 * The improved transparency targets (rendering/terrain rules 94 to 101, rendering/shaders-core 9 to 16) sharing the depth renderbuffer of the world framebuffer:
 * depth bounds (RGBA 32-bit float), culled depth bounds and the eight transmittance bins as texture arrays on units of uTextures, and the accumulation (RGBA 16-bit float).
 */
class OpenGlTransparencyTargets(private val system: OpenGlRenderSystem) : TransparencyTargets {
    override val boundsUnit = system.textureUnits.allocate()
    override val binsUnit = system.textureUnits.allocate()
    private val cullShader = system.shader.create(libreblock("transparency/cull")) { FullScreenShader(it) }
    private val compositeShader = system.shader.create(libreblock("transparency/composite")) { FullScreenShader(it) }
    private var vao = -1
    private var size = Vec2i.EMPTY
    private var depth = -1
    private var bounds = -1
    private var culled = -1
    private var bins = -1
    private var accumulation = -1
    private var boundsFbo = -1
    private var culledFbo = -1
    private var binsFbo = -1
    private var accumulationFbo = -1
    private var viewport = Vec2i.EMPTY

    private class FullScreenShader(native: NativeShader) : Shader(native)

    /** A texture of the target size; arrays are made on their own [unit], so no texture array of uTextures is unbound */
    private fun create(target: Int, internal: Int, layers: Int, unit: Int = 0): Int {
        val texture = gl { glGenTextures() }
        system.activeTexture(unit)
        gl { glBindTexture(target, texture) }
        if (target == GL_TEXTURE_2D_ARRAY) {
            gl { glTexImage3D(target, 0, internal, size.x, size.y, layers, 0, GL_RGBA, GL_FLOAT, 0L) }
        } else {
            gl { glTexImage2D(target, 0, internal, size.x, size.y, 0, GL_RGBA, GL_FLOAT, 0L) }
        }
        gl { glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_NEAREST) }
        gl { glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_NEAREST) }
        gl { glTexParameteri(target, GL_TEXTURE_MAX_LEVEL, 0) }
        gl { glBindTexture(target, 0) }
        system.boundTexture = -1
        return texture
    }

    private fun framebuffer(vararg colors: Pair<Int, Int>): Int {
        val fbo = gl { glGenFramebuffers() }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, fbo) }
        for ((index, color) in colors.withIndex()) {
            if (color.second < 0) gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + index, GL_TEXTURE_2D, color.first, 0) } else gl { glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + index, color.first, 0, color.second) }
        }
        gl { glDrawBuffers(IntArray(colors.size) { GL_COLOR_ATTACHMENT0 + it }) }
        gl { glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth) }
        val status = gl { glCheckFramebufferStatus(GL_FRAMEBUFFER) }
        check(status == GL_FRAMEBUFFER_COMPLETE) { "Transparency target is incomplete: $status" }
        return fbo
    }

    private fun prepare(framebuffer: Framebuffer) {
        if (vao < 0) {
            vao = gl { glGenVertexArrays() }
            cullShader.load()
            compositeShader.load()
        }
        val depth = (framebuffer.depth as OpenGlDepthAttachment).id
        if (depth == this.depth && framebuffer.size == size) return
        delete()
        this.depth = depth
        size = framebuffer.size
        bounds = create(GL_TEXTURE_2D, GL_RGBA32F, 1)
        culled = create(GL_TEXTURE_2D_ARRAY, GL_RGBA32F, 1, boundsUnit)
        bins = create(GL_TEXTURE_2D_ARRAY, GL_RGBA16F, 2, binsUnit)
        accumulation = create(GL_TEXTURE_2D, GL_RGBA16F, 1)
        boundsFbo = framebuffer(bounds to -1)
        culledFbo = framebuffer(culled to 0)
        binsFbo = framebuffer(bins to 0, bins to 1)
        accumulationFbo = framebuffer(accumulation to -1)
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

    private fun stage(equation: Int) {
        system.set(RenderSettings(depth = DepthFunctions.GREATER_OR_EQUAL, depthMask = false, blending = true, sourceRGB = BlendingFunctions.ONE, destinationRGB = BlendingFunctions.ONE, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE))
        gl { glBlendEquation(equation) }
    }

    private fun drawFullScreen(shader: Shader, uniforms: NativeShader.() -> Unit) {
        shader.use()
        shader.native.uniforms()
        system.polygonMode = PolygonModes.FILL
        gl { glBindVertexArray(vao) }
        system.boundVao = vao
        gl { glDrawArrays(GL_TRIANGLES, 0, 3) }
    }

    override fun bounds(framebuffer: Framebuffer) {
        prepare(framebuffer)
        viewport = system.viewport
        gl { glColorMask(true, true, true, true) }
        clear(binsFbo, 2, ZERO)
        clear(accumulationFbo, 1, ZERO)
        clear(boundsFbo, 1, floatArrayOf(-Float.MAX_VALUE, 0.0f, 0.0f, 0.0f))
        bindTexture(boundsUnit, GL_TEXTURE_2D_ARRAY, culled)
        bindTexture(binsUnit, GL_TEXTURE_2D_ARRAY, bins)
        stage(GL_MAX)
    }

    override fun cull(depth: FloatArray) {
        gl { glBlendEquation(GL_FUNC_ADD) }
        gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, boundsFbo) }
        gl { glBindFramebuffer(GL_DRAW_FRAMEBUFFER, culledFbo) }
        gl { glBlitFramebuffer(0, 0, size.x, size.y, 0, 0, size.x, size.y, GL_COLOR_BUFFER_BIT, GL_NEAREST) }
        bind(culledFbo)
        system.set(RenderSettings(depth = DepthFunctions.GREATER_OR_EQUAL, depthMask = true, faceCulling = false, blending = false))
        bindTexture(0, GL_TEXTURE_2D, bounds)
        drawFullScreen(cullShader) {
            setTexture("uBounds", 0)
            setVec3f("uOitDepth", Vec3f(depth[0], depth[1], depth[2]))
        }
        bindTexture(0, GL_TEXTURE_2D, 0)
    }

    override fun transmittance() {
        bind(binsFbo)
        bindTexture(binsUnit, GL_TEXTURE_2D_ARRAY, 0)
        stage(GL_FUNC_ADD)
    }

    override fun accumulate() {
        bind(accumulationFbo)
        bindTexture(binsUnit, GL_TEXTURE_2D_ARRAY, bins)
        stage(GL_FUNC_ADD)
    }

    override fun composite(framebuffer: Framebuffer) {
        (framebuffer as OpenGlFramebuffer).bind()
        system.set(RenderSettings(depth = DepthFunctions.ALWAYS, depthMask = true, faceCulling = false, blending = true, sourceRGB = BlendingFunctions.ONE, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA))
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
        gl { glDeleteFramebuffers(intArrayOf(boundsFbo, culledFbo, binsFbo, accumulationFbo)) }
        gl { glDeleteTextures(intArrayOf(bounds, culled, bins, accumulation)) }
        bounds = -1
        depth = -1
        size = Vec2i.EMPTY
    }

    override fun unload() {
        delete()
        if (vao >= 0) {
            gl { glDeleteVertexArrays(vao) }
            if (system.boundVao == vao) system.boundVao = -1
            vao = -1
            cullShader.unload()
            compositeShader.unload()
        }
        system.textureUnits.release(boundsUnit)
        system.textureUnits.release(binsUnit)
    }

    private companion object {
        val ZERO = FloatArray(4)
    }
}
