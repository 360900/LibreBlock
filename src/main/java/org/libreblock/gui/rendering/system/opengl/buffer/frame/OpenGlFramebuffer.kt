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

package org.libreblock.gui.rendering.system.opengl.buffer.frame

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.FramebufferState
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.OpenGlBufferAttachment
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.depth.OpenGlDepthAttachment
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.stencil.OpenGlStencilAttachment
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.texture.OpenGlTextureAttachment
import org.libreblock.gui.rendering.system.opengl.error.MemoryLeakException
import org.lwjgl.opengl.GL30.*

class OpenGlFramebuffer(
    val system: OpenGlRenderSystem,
    override val size: Vec2i,
    override val scale: Float,
    texture: TextureModes? = null,
    depth: DepthModes? = null,
    stencil: StencilModes? = null,
    depthTexture: Boolean = false,
    private val sharedColor: Framebuffer? = null,
) : Framebuffer {
    private var scaled = size
    override var state: FramebufferState = FramebufferState.PREPARING
        private set

    internal var id = -1
        private set
    private var colorFbo = -1
    private var colorFboTexture = -1

    private val ownTexture = texture?.let { OpenGlTextureAttachment(system, size, it) }
    override val texture: OpenGlTextureAttachment? = ownTexture ?: sharedColor?.let { source ->
        (source as? OpenGlFramebuffer)?.texture ?: throw IllegalArgumentException("Can not share the color texture of $source")
    }
    override val depth = depth?.let { OpenGlDepthAttachment(system, size, it, depthTexture) }
    override val stencil = stencil?.let { OpenGlStencilAttachment(system, size, it) }


    init {
        if (ownTexture != null && sharedColor != null) throw IllegalArgumentException("A framebuffer can not have its own and a shared color texture!")
        if (ownTexture == null && sharedColor == null && depth == null && stencil == null) throw IllegalArgumentException("This framebuffer does nothing!")
        if (scale <= 0.0f) throw IllegalArgumentException("Invalid scale: $scale")
        if (size.x <= 0 || size.y <= 0) throw IllegalArgumentException("Invalid framebuffer size: $size")
    }

    override fun init() {
        check(state == FramebufferState.PREPARING) { "Framebuffer was already initialized!" }
        system.log { "Init framebuffer $this" }
        id = gl { glGenFramebuffers() }
        unsafeBind()

        this.scaled = if (scale == 1.0f) size else Vec2i((size.x * scale).toInt(), (size.y * scale).toInt())

        val color = this.texture
        if (color != null) {
            ownTexture?.init()
            attach(color)
        }

        if (depth != null) {
            depth.init()
            attach(depth)
        }

        if (stencil != null) {
            stencil.init()
            attach(stencil)
        }

        if (this.texture == null) gl { glDrawBuffers(intArrayOf(GL_NONE)) }

        val state = gl { glCheckFramebufferStatus(GL_FRAMEBUFFER) }
        check(state == GL_FRAMEBUFFER_COMPLETE) { "Framebuffer is incomplete: $state" }
        this.state = FramebufferState.COMPLETE
    }

    fun bind() {
        check(state == FramebufferState.COMPLETE) { "Framebuffer is incomplete: $state" }
        texture?.unbind()
        unsafeBind()
        system.viewport = scaled
    }

    /** Binds a framebuffer with only this framebuffer's colour attachment, for post passes that may sample its depth. */
    fun bindColorOnly() {
        check(state == FramebufferState.COMPLETE) { "Framebuffer is incomplete: $state" }
        val color = texture ?: throw IllegalStateException("Framebuffer has no colour attachment")
        if (colorFbo < 0) colorFbo = gl { glGenFramebuffers() }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, colorFbo) }
        if (colorFboTexture != color.id) {
            attach(color)
            colorFboTexture = color.id
        }
        system.viewport = scaled
    }

    private fun unsafeBind() {
        system.log { "Binding framebuffer $this" }
        gl { glBindFramebuffer(GL_FRAMEBUFFER, id) }
    }

    private fun attach(renderbuffer: OpenGlBufferAttachment) {
        gl { glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, renderbuffer.id) }
    }

    private fun attach(texture: OpenGlTextureAttachment) {
        if (texture.array) gl { glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, texture.id, 0, 0) } else gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture.id, 0) }
    }

    override val textureUnit: Int get() = texture?.unit ?: -1

    private fun attach(depth: OpenGlDepthAttachment) {
        if (depth.asTexture) {
            gl { glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, depth.id, 0) }
        } else {
            gl { glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth.id) }
        }
    }

    override fun delete() {
        check(state == FramebufferState.COMPLETE) { "Framebuffer is incomplete: $state" }

        if (sharedColor == null) this.texture?.unload()
        depth?.unload()
        stencil?.unload()

        gl { glDeleteFramebuffers(id) }
        if (colorFbo >= 0) gl { glDeleteFramebuffers(colorFbo) }
        id = -1
        colorFbo = -1
        colorFboTexture = -1
        state = FramebufferState.DELETED
    }

    override fun bindTexture() {
        check(state == FramebufferState.COMPLETE) { "Framebuffer is incomplete: $state" }
        texture?.bind()
    }

    protected fun finalize() {
        if (state == FramebufferState.COMPLETE && system.active) {
            MemoryLeakException("Framebuffer has not been unloaded!").printStackTrace()
        }
    }

    override fun toString() = "OpenGLFramebuffer(size=$size, texture=$texture, depth=$depth, state=$state)"
}
