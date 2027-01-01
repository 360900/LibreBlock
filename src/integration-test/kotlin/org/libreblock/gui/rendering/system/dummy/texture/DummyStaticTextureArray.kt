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

package org.libreblock.gui.rendering.system.dummy.texture

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.StaticTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureData

class DummyStaticTextureArray(context: RenderContext, override val maxLayers: Int = 2048) : StaticTextureArray(context, false, 0) {

    val textureIndices: Set<Int> get() = layout.indices.toSet()

    /** The device limit, null for the one of the render system */
    var limit: Int? = MAX_RESOLUTION
    override val maxResolution get() = limit ?: super.maxResolution

    fun slot(texture: Texture) = layout[texture]

    override fun upload(textures: Collection<Texture>) {
        if (state != TextureArrayStates.LOADED && state != TextureArrayStates.UPLOADED) throw IllegalStateException("Not loaded!")
        for ((resolution, group) in textures.groupBy { if (it.state == TextureStates.LOADED) TextureArrayLayout.resolution(it.size, maxResolution) else TextureArrayLayout.MIN_RESOLUTION }) {
            if (resolution < 0) continue
            layout.add(resolution, group, maxLayers)
        }
        for (texture in textures) {
            val slot = layout[texture]
            texture.renderData = if (slot != null && texture.state == TextureStates.LOADED) OpenGlTextureData.of(slot) else DummyTextureRenderData
            if (texture.loader !is DummyTextureLoader) continue
            texture.state = TextureStates.LOADED
        }
    }

    override fun upload(latch: AbstractLatch?) {
        val first = state == TextureArrayStates.LOADED
        super.upload(latch)
        if (first) {
            animator.init()
        }
        refreshShaders()
    }

    override fun reupload(slots: List<TextureArrayLayout.Slot>) {
        for (slot in slots) slot.texture.renderData = OpenGlTextureData.of(slot)
    }

    override fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int) {
        shader.native.setTexture("$name[$index]", textureUnit)
    }

    override fun unload(textures: Collection<Texture>) {
        layout.remove(textures)
    }

    override fun update(texture: Texture) = Unit

    override fun findResolution(size: Vec2i) = size

    companion object {
        const val MAX_RESOLUTION = 2048
    }
}
