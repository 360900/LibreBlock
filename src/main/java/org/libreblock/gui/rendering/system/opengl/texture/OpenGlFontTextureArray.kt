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

package org.libreblock.gui.rendering.system.opengl.texture

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.array.font.FontCompressions
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray.Companion.rgba
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL30.*
import java.nio.ByteBuffer

class OpenGlFontTextureArray(
    val system: OpenGlRenderSystem,
    compressed: FontCompressions,
) : FontTextureArray(system.context, RESOLUTION, compressed) {
    val index = system.textureUnits.allocate()
    private var handle = -1


    override fun upload(latch: AbstractLatch?) {
        this.handle = OpenGlTextureUtil.createTextureArray(index, 0)

        // layers only need to be as large as the largest font texture
        val resolution = Integer.highestOneBit(maxOf(1, textures.maxOfOrNull { maxOf(it.size.x, it.size.y) } ?: 1) * 2 - 1).coerceAtMost(RESOLUTION)

        gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, resolution, resolution, textures.size, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }

        var index = 0
        for (texture in textures) {
            val size = texture.size

            val uvEnd = if (size.x == resolution && size.y == resolution) null else Vec2f(size) / resolution

            texture.renderData = OpenGlTextureData(this.index, index++, uvEnd)

            val buffer = texture.data.buffer
            val next = rgba(buffer)

            next.data.position(0)
            next.data.limit(next.data.capacity())

            // sub-images shorter than the layer are rejected by some drivers
            val upload = if (next.size.y >= resolution) next else next.create(Vec2i(next.size.x, resolution)).also { it.data.put(0, next.data, 0, next.size.x * next.size.y * 4) }

            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, index - 1, upload.size.x, upload.size.y, 1, upload.glFormat, upload.glType, upload.data) }
            texture.data = TextureData.NULL // fonts are built again on reload, the layer is all that is needed
        }

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Loaded ${textures.size} font textures" }
        state = TextureArrayStates.UPLOADED
    }

    override fun clear() {
        if (handle >= 0) {
            gl { glDeleteTextures(handle) }
            if (system.boundTexture == handle) system.boundTexture = -1
            handle = -1
        }
        super.clear()
    }

    override fun use(shader: TextureShader, name: String) {
        if (state != TextureArrayStates.UPLOADED) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
        shader.use()

        shader.native.setTexture("$name[$index]", index)
    }


    private fun load(texture: Texture) {
        if (texture.state != TextureStates.LOADED) texture.load(context)
    }

    override fun load(latch: AbstractLatch?) {
        if (state != TextureArrayStates.PREPARING) throw IllegalStateException("Already loaded!")
        system.log { "Loading font texture" }
        for (texture in textures) {
            load(texture)
        }
        state = TextureArrayStates.LOADED
    }

    private companion object {
        const val RESOLUTION = 1024
    }
}
