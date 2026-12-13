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
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout.Companion.MAX_RESOLUTION
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout.Companion.RESOLUTIONS
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout.LayeredArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL11.glGetInteger
import org.lwjgl.opengl.GL11.glGetTexImage
import org.lwjgl.opengl.GL13.*
import org.lwjgl.opengl.GL30.GL_MAX_ARRAY_TEXTURE_LAYERS
import org.lwjgl.opengl.GL30.GL_TEXTURE_2D_ARRAY
import org.lwjgl.system.MemoryUtil
import java.nio.ByteBuffer

class OpenGlTextureArray(
    val system: OpenGlRenderSystem,
    async: Boolean,
    mipmaps: Int,
) : StaticTextureArray(system.context, async, mipmaps) {
    private val layout = TextureArrayLayout(system.textureUnits)
    private val handles: MutableMap<LayeredArray, Int> = mutableMapOf()
    private val allocated: MutableMap<LayeredArray, Int> = mutableMapOf()

    private val resolution = Array<MutableList<Texture>>(RESOLUTIONS.size) { mutableListOf() }
    private var placing = false
    private val unfilled: MutableList<Pair<LayeredArray, Texture>> = mutableListOf()


    override fun checkReady() {
        if (state != TextureArrayStates.UPLOADED) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
    }

    override fun arrayIndices(): Collection<Int> = layout.indices

    override fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int) {
        shader.native.setTexture("$name[$index]", textureUnit)
    }

    override fun findResolution(size: Vec2i): Vec2i {
        if (size.x >= MAX_RESOLUTION || size.y >= MAX_RESOLUTION) return Vec2i(MAX_RESOLUTION)
        val resolution = TextureArrayLayout.resolution(size)
        if (resolution < 0) return Vec2i(0, 0)
        return Vec2i(resolution)
    }

    private fun glUpload(texture: Texture, resolution: Int) {
        val data = texture.renderData.cast<OpenGlTextureData>()

        for ((level, image) in texture.data.collect().withIndex()) {
            if (level > this.mipmaps) break
            val buffer = texture.sampler.fill(image, resolution shr level)
            buffer.data.position(0)
            buffer.data.limit(buffer.data.capacity())
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, data.index, buffer.size.x, buffer.size.y, 1, buffer.glFormat, buffer.glType, buffer.data) }
        }
    }

    private fun bind(array: LayeredArray) {
        val handle = handles[array] ?: error("Texture array ${array.unit} is not uploaded!")
        system.activeTexture(array.unit)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, handle) }
        system.boundTexture = handle
    }

    private fun resize(array: LayeredArray) {
        val previous = allocated[array] ?: 0
        if (previous >= array.layers) return
        val resolution = array.resolution
        system.log { "Allocating ${array.layers} layers of ${resolution}x${resolution} static textures" }
        if (array !in handles) handles[array] = OpenGlTextureUtil.createTextureArray(array.unit, mipmaps) else bind(array)

        val copies = if (previous == 0) emptyList() else (0..mipmaps).map { level ->
            val size = resolution shr level
            MemoryUtil.memAlloc(size * size * 4 * previous).also { gl { glGetTexImage(GL_TEXTURE_2D_ARRAY, level, GL_RGBA, GL_UNSIGNED_BYTE, it) } }
        }
        for (level in 0..mipmaps) {
            val size = resolution shr level
            gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, level, GL_RGBA8, size, size, array.layers, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
        }
        for ((level, copy) in copies.withIndex()) {
            val size = resolution shr level
            gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, level, 0, 0, 0, size, size, previous, GL_RGBA, GL_UNSIGNED_BYTE, copy) }
            MemoryUtil.memFree(copy)
        }
        allocated[array] = array.layers
    }

    override fun update(texture: Texture) {
        val data = texture.renderData.cast<OpenGlTextureData>()
        val array = layout[texture]?.array ?: error("Texture array ${data.array} is not uploaded!")
        bind(array)
        glUpload(texture, array.resolution)
    }


    override fun upload(textures: Collection<Texture>) {
        if (state != TextureArrayStates.LOADED && state != TextureArrayStates.UPLOADED) throw IllegalStateException("Not loaded!")

        for (texture in textures) {
            if (texture.size.x > MAX_RESOLUTION || texture.size.y > MAX_RESOLUTION) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Texture $texture exceeds max resolution ($MAX_RESOLUTION): ${texture.size}" }
                continue
            }

            val index = RESOLUTIONS.indexOf(TextureArrayLayout.resolution(texture.size))
            if (index == -1) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find texture array for $texture" }
                continue
            }

            this.resolution[index] += texture
        }
    }

    override fun upload(latch: AbstractLatch?) {
        val first = state == TextureArrayStates.LOADED
        super.upload(latch)
        val maxLayers = glGetInteger(GL_MAX_ARRAY_TEXTURE_LAYERS).coerceIn(1, ShaderTextureIds.MAX_LAYERS)
        var total = 0
        for ((index, textures) in resolution.withIndex()) {
            if (textures.isEmpty()) continue
            val resolution = RESOLUTIONS[index]
            val slots = layout.add(resolution, textures, maxLayers)
            textures.clear()

            uploadSlots(slots)
            total += slots.size
        }

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Loaded ${named.size} textures containing ${animator.size} animated ones, uploaded $total into ${layout.size} arrays!" }

        if (first) {
            animator.init()
        }
        refreshShaders()
    }

    private fun uploadSlots(slots: List<TextureArrayLayout.Slot>) {
        for ((array, added) in slots.groupBy { it.array }) {
            resize(array)
            bind(array)
            for (slot in added) {
                val texture = slot.texture
                val size = texture.size
                val uvEnd = if (size.x == array.resolution && size.y == array.resolution) null else Vec2f(size) / array.resolution
                texture.renderData = OpenGlTextureData(array.unit, slot.layer, uvEnd, texture.sampler.flags(size.x, size.y, array.resolution))
                if (placing) unfilled += array to texture else fill(texture, array.resolution)
            }
        }
    }

    private fun fill(texture: Texture, resolution: Int) {
        glUpload(texture, resolution)
        if (texture.animation == null) {
            texture.data = TextureData.NULL
        }
    }

    override fun place(latch: AbstractLatch?) {
        placing = true
        try {
            upload(latch)
        } finally {
            placing = false
        }
    }

    override fun uploads(): List<() -> Unit> {
        val uploads = unfilled.map { (array, texture) -> { bind(array); fill(texture, array.resolution) } }
        unfilled.clear()
        return uploads
    }

    override fun uploaded() = layout.textures

    override fun reupload(textures: Collection<Texture>) {
        for (handle in handles.values) gl { glDeleteTextures(handle) }
        handles.clear()
        allocated.clear()
        system.boundTexture = -1
        uploadSlots(textures.filter { it.state == TextureStates.LOADED }.mapNotNull { layout[it] })
    }

    override fun arrayCount(): Int = layout.size

    override fun unload(textures: Collection<Texture>) {
        val unloaded = textures.toSet()
        unfilled.removeAll { it.second in unloaded }
        for (array in layout.remove(textures)) {
            val handle = handles.remove(array) ?: continue
            allocated -= array
            gl { glDeleteTextures(handle) }
            if (system.boundTexture == handle) {
                system.boundTexture = -1
            }
        }
        for (queued in resolution) {
            queued.clear()
        }
    }
}
