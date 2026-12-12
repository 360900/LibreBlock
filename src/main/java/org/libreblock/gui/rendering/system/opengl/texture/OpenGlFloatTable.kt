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

package org.libreblock.gui.rendering.system.opengl.texture

import org.libreblock.gui.rendering.system.base.texture.FloatTable
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE
import org.lwjgl.opengl.GL12.GL_TEXTURE_MAX_LEVEL
import org.lwjgl.opengl.GL12.glTexImage3D
import org.lwjgl.opengl.GL13.GL_TEXTURE0
import org.lwjgl.opengl.GL13.glActiveTexture
import org.lwjgl.opengl.GL30.GL_RGBA32F
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY
import java.nio.FloatBuffer

/** A one layer float texture array on its own texture unit, so it is addressed like every other array of uTextures. */
class OpenGlFloatTable(private val system: OpenGlRenderSystem) : FloatTable {
    override val unit = system.textureUnits.allocate()
    private var handle = -1

    override fun upload(width: Int, height: Int, data: FloatBuffer) {
        gl { glActiveTexture(GL_TEXTURE0 + unit) }
        if (handle < 0) {
            handle = gl { glGenTextures() }
            gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
            gl { glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE) }
            gl { glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE) }
            gl { glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST) }
            gl { glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST) }
            gl { glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, 0) }
        } else {
            gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
        }
        system.boundTexture = handle
        gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA32F, width, height, 1, 0, GL_RGBA, GL_FLOAT, data) }
    }

    override fun unload() {
        if (handle < 0) return
        gl { glDeleteTextures(handle) }
        if (system.boundTexture == handle) system.boundTexture = -1
        handle = -1
    }
}
