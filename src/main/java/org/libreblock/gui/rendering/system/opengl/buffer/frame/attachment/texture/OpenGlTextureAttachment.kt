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

package org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.texture

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.AttachmentStates
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureAttachment
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.attachment.OpenGlFramebufferAttachment
import org.lwjgl.opengl.GL30.*
import java.nio.ByteBuffer

class OpenGlTextureAttachment(
    system: OpenGlRenderSystem,
    size: Vec2i,
    override val mode: TextureModes,
) : OpenGlFramebufferAttachment(system, size), TextureAttachment {
    var id = -1

    /** The uTextures unit an [TextureModes.ARRAY] texture lives on, else -1 */
    var unit = -1
        private set

    val array: Boolean get() = mode == TextureModes.ARRAY || mode == TextureModes.GUI_PICTURE

    override fun init() {
        if (state != AttachmentStates.PREPARING) throw IllegalStateException("Already initialized (state=$state)")

        id = gl { glGenTextures() }
        if (array) {
            unit = if (mode == TextureModes.GUI_PICTURE) system.textureUnits.picture else system.textureUnits.allocate()
            system.activeTexture(unit)
            gl {
                glBindTexture(GL_TEXTURE_2D_ARRAY, id)
                glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, size.x, size.y, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L)
                glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
                glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
                glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, 0)
            }
            system.boundTexture = -1
            state = AttachmentStates.GENERATED
            return
        }
        system.activeTexture(system.framebufferTextureIndex)
        gl { glBindTexture(GL_TEXTURE_2D, id) }
        system.boundTexture = id
        gl { glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, size.x, size.y, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST) }
        gl { glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST) }

        state = AttachmentStates.GENERATED
    }


    fun bind() {
        if (state != AttachmentStates.GENERATED) throw IllegalStateException("Not loaded (state=$state)")
        if (array) return bindArray(id)


        if (system.boundTexture != id) {
            system.activeTexture(system.framebufferTextureIndex)
            gl { glBindTexture(GL_TEXTURE_2D, id) }
            system.boundTexture = id
        }
    }

    /** Takes an array texture off its unit while it is drawn into, so no sampler of uTextures can read it then */
    fun unbind() {
        if (array && state == AttachmentStates.GENERATED) bindArray(0)
    }

    private fun bindArray(texture: Int) {
        system.activeTexture(unit)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, texture) }
        system.boundTexture = -1
    }

    override fun unload() {
        if (state != AttachmentStates.GENERATED) throw IllegalStateException("Not loaded (state=$state)")
        gl { glDeleteTextures(id) }
        id = -1
        if (mode == TextureModes.ARRAY && unit >= 0) system.textureUnits.release(unit)
        unit = -1
        state = AttachmentStates.UNLOADED
    }
}
