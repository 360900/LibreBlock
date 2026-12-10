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
import de.bixilon.kutil.cast.CastUtil.cast
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL13.*
import org.lwjgl.opengl.GL30.GL_MAX_ARRAY_TEXTURE_LAYERS
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY
import java.nio.ByteBuffer

class OpenGlTextureArray(
    val system: OpenGlRenderSystem,
    async: Boolean,
    mipmaps: Int,
) : StaticTextureArray(system.context, async, mipmaps) {
    private val handles: MutableMap<Int, Int> = mutableMapOf()
    private val indices: MutableList<Int> = mutableListOf()
    private val sessionIndices: MutableList<Int> = mutableListOf()
    private val atlasIndices: MutableList<Int> = mutableListOf()

    private val resolution = Array<MutableList<Texture>>(RESOLUTIONS.size) { mutableListOf() }


    override fun checkReady() {
        if (state != TextureArrayStates.UPLOADED) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
    }

    override fun arrayIndices(): Collection<Int> = indices

    override fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int) {
        shader.native.setTexture("$name[$index]", textureUnit)
    }

    override fun findResolution(size: Vec2i): Vec2i {
        if (size.x >= MAX_RESOLUTION || size.y >= MAX_RESOLUTION) return Vec2i(MAX_RESOLUTION)
        val array = findArray(size)
        if (array < 0) return Vec2i(0, 0)
        return Vec2i(RESOLUTIONS[array])
    }

    private fun findArray(size: Vec2i): Int {
        for ((index, resolution) in RESOLUTIONS.withIndex()) {
            if (size.x > resolution || size.y > resolution) continue
            return index
        }

        return -1
    }

    private fun glUpload(texture: Texture) {
        val data = texture.renderData.cast<OpenGlTextureData>()

        for ((level, buffer) in texture.data.collect().withIndex()) {
            if (level > this.mipmaps) break
            buffer.data.position(0)
            buffer.data.limit(buffer.data.capacity())
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, data.index, buffer.size.x, buffer.size.y, 1, buffer.glFormat, buffer.glType, buffer.data) }
        }
    }


    private fun upload(active: Int, resolution: Int, textures: List<Texture>): Int {
        system.log { "Uploading ${resolution}x${resolution} static textures" }
        val handle = OpenGlTextureUtil.createTextureArray(active, mipmaps)

        for (level in 0..mipmaps) {
            gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, level, GL_RGBA8, resolution shr level, resolution shr level, textures.size, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        }

        var textureId = 0
        for (texture in textures) {
            val size = texture.size
            val uvEnd = if (size.x == resolution && size.y == resolution) null else Vec2f(size) / resolution
            texture.renderData = OpenGlTextureData(active, textureId++, uvEnd)

            glUpload(texture)

            if (texture.animation == null) {
                texture.data = TextureData.NULL
            }
        }

        return handle
    }

    override fun update(texture: Texture) {
        val data = texture.renderData.cast<OpenGlTextureData>()

        val handle = handles[data.array] ?: error("Texture array ${data.array} is not uploaded!")
        assert(handle >= 0)

        gl { glActiveTexture(GL_TEXTURE0 + data.array) }
        if (system.boundTexture != handle) {
            gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
            system.boundTexture = handle
        }

        glUpload(texture)
    }


    override fun upload(textures: Collection<Texture>) {
        if (state != TextureArrayStates.LOADED && state != TextureArrayStates.UPLOADED) throw IllegalStateException("Not loaded!")

        for (texture in textures) {
            if (texture.size.x > MAX_RESOLUTION || texture.size.y > MAX_RESOLUTION) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Texture $texture exceeds max resolution ($MAX_RESOLUTION): ${texture.size}" }
                continue
            }

            val arrayId = findArray(texture.size)
            if (arrayId == -1) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find texture array for $arrayId" }
                continue
            }

            this.resolution[arrayId] += texture
        }
    }

    override fun upload(latch: AbstractLatch?) {
        val first = state == TextureArrayStates.LOADED
        super.upload(latch)
        val maxLayers = maxOf(1, glGetInteger(GL_MAX_ARRAY_TEXTURE_LAYERS))
        var total = 0
        for ((index, textures) in resolution.withIndex()) {
            if (textures.isEmpty()) continue

            for (shard in textures.toList().chunked(maxLayers)) {
                val active = system.allocateTextureIndex()
                indices += active
                if (!first) {
                    if (shard.all { it in atlasTextures }) atlasIndices += active else sessionIndices += active
                }

                handles[active] = upload(active, RESOLUTIONS[index], shard)
                total += shard.size
            }
            textures.clear()
        }

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Loaded ${named.size} textures containing ${animator.size} animated ones, split into $total layers!" }

        if (first) {
            animator.init()
        }
        refreshShaders()
    }

    override fun arrayCount(): Int = indices.size

    override fun unloadSessionArrays() {
        unloadArrays(sessionIndices)
    }

    override fun unloadAtlasArrays() {
        unloadArrays(atlasIndices)
    }

    private fun unloadArrays(toUnload: MutableList<Int>) {
        for (active in toUnload) {
            val handle = handles.remove(active) ?: continue
            gl { glDeleteTextures(handle) }
            indices.remove(active)
            system.releaseTextureIndex(active)
            if (system.boundTexture == handle) {
                system.boundTexture = -1
            }
        }
        toUnload.clear()
        for (textures in resolution) {
            textures.clear()
        }
    }

    private companion object {
        const val MAX_RESOLUTION = 2048
        val RESOLUTIONS = intArrayOf(16, 32, 64, 128, 256, 512, 1024, MAX_RESOLUTION) // A 12x12 texture will be saved in texture id 0 (in 0 are only 16x16 textures). Animated textures get split
    }
}
