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

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureArray
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import java.util.concurrent.ConcurrentHashMap

class DummyDynamicTextureArray(context: RenderContext, initialSize: Int = 1, mipmaps: Int = 0, resolution: Int = 64) : DynamicTextureArray(context, initialSize, mipmaps, resolution) {
    val index = context.system.textureUnits.allocate()

    /** The levels last written to each layer */
    val layers: MutableMap<Int, List<TextureBuffer>> = ConcurrentHashMap()

    override fun createTexture(identifier: Any, index: Int) = DummyDynamicTexture(identifier, ShaderTextureIds.of(this.index, index))

    init {
        upload(null) // like the render loader does for the real arrays
    }

    override fun unload() = unloaded()
    override fun unsafeUse(shader: TextureShader, name: String) = Unit
    /** Serialized with the layer uploads, as on the render thread */
    override fun upload(layers: Int, resolution: Int) = synchronized(this) {
        val textures = this.textures
        val written = mutableListOf<Pair<Int, DynamicTexture>>()
        for ((index, reference) in textures.withIndex()) {
            if (index >= layers) break
            val texture = reference?.get() ?: continue
            if (texture.data == null) continue
            this.layers[index] = levels(texture, resolution)
            written += index to texture
        }
        uploaded(layers, written, resolution)
    }

    override fun extend(layers: Int, resolution: Int): List<Pair<Int, DynamicTexture>>? {
        upload(layers, resolution)
        return emptyList()
    }

    /** Wraps each single layer upload */
    var aroundLayerUpload: (() -> Unit) -> Unit = { it() }

    override fun upload(index: Int, texture: DynamicTexture) = aroundLayerUpload {
        uploadOwned(index, texture) { resolution -> synchronized(this) { layers[index] = levels(texture, resolution) } }
    }
}
