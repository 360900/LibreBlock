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

package org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.depth

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.AttachmentStates
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthAttachment
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.OpenGlFramebufferAttachment
import org.lwjgl.opengl.GL30.*
import java.nio.ByteBuffer

class OpenGlDepthAttachment(
    system: OpenGlRenderSystem,
    size: Vec2i,
    override val mode: DepthModes,
    val asTexture: Boolean = false,
) : OpenGlFramebufferAttachment(system, size), DepthAttachment {
    var id = -1
        private set

    override fun init() {
        check(state == AttachmentStates.PREPARING) { "Can not init depth attachment in $state" }
        if (asTexture) {
            id = gl { glGenTextures() }
            system.activeTexture(system.framebufferTextureIndex)
            gl { glBindTexture(GL_TEXTURE_2D, id) }
            system.boundTexture = id
            gl { glTexImage2D(GL_TEXTURE_2D, 0, mode.gl, size.x, size.y, 0, GL_DEPTH_COMPONENT, mode.type, null as ByteBuffer?) }
            gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST) }
            gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST) }
            gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0) }
        } else {
            id = gl { glGenRenderbuffers() }
            gl { glBindRenderbuffer(GL_RENDERBUFFER, id) }
            gl { glRenderbufferStorage(GL_RENDERBUFFER, mode.gl, size.x, size.y) }
        }
        state = AttachmentStates.GENERATED
    }

    fun bind() {
        check(state == AttachmentStates.GENERATED) { "Not loaded (state=$state)" }
        if (!asTexture) {
            gl { glBindRenderbuffer(GL_RENDERBUFFER, id) }
            return
        }
        if (system.boundTexture != id) {
            system.activeTexture(system.framebufferTextureIndex)
            gl { glBindTexture(GL_TEXTURE_2D, id) }
            system.boundTexture = id
        }
    }

    override fun unload() {
        check(state == AttachmentStates.GENERATED) { "Not loaded (state=$state)" }
        if (asTexture) {
            gl { glDeleteTextures(id) }
        } else {
            gl { glDeleteRenderbuffers(id) }
        }
        id = -1
        state = AttachmentStates.UNLOADED
    }

    companion object {
        val DepthModes.gl: Int
            get() = when (this) {
                DepthModes.DEPTH8 -> GL_DEPTH_COMPONENT16
                DepthModes.DEPTH24 -> GL_DEPTH_COMPONENT24
                DepthModes.DEPTH32 -> GL_DEPTH_COMPONENT32
                DepthModes.DEPTH32F -> GL_DEPTH_COMPONENT32F
                else -> throw IllegalArgumentException("OpenGL does not support depth mode: $this")
            }

        val DepthModes.type: Int
            get() = when (this) {
                DepthModes.DEPTH8 -> GL_UNSIGNED_SHORT
                DepthModes.DEPTH24, DepthModes.DEPTH32 -> GL_UNSIGNED_INT
                DepthModes.DEPTH32F -> GL_FLOAT
                else -> throw IllegalArgumentException("OpenGL does not support depth texture mode: $this")
            }
    }
}
