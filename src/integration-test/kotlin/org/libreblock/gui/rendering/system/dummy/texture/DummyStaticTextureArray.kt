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
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.TreeSet

class DummyStaticTextureArray(context: RenderContext) : StaticTextureArray(context, false, 0) {
    private val indices = mutableListOf<Int>()
    private val sessionIndices = mutableListOf<Int>()
    private val atlasIndices = mutableListOf<Int>()
    private val freeIndices = TreeSet<Int>()
    private var nextIndex = 0

    val textureIndices: Set<Int> get() = indices.toSet()

    override fun upload(textures: Collection<Texture>) {
        if (textures.isEmpty()) return
        val index = freeIndices.pollFirst() ?: nextIndex++
        indices += index
        if (state == TextureArrayStates.UPLOADED) {
            if (textures.all { it in atlasTextures }) {
                atlasIndices += index
            } else {
                sessionIndices += index
            }
        }
        for (texture in textures) {
            texture.renderData = DummyTextureRenderData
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

    override fun arrayCount(): Int = indices.size

    override fun arrayIndices(): Collection<Int> = indices

    override fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int) {
        shader.native.setTexture("$name[$index]", textureUnit)
    }

    override fun unloadSessionArrays() {
        unloadArrays(sessionIndices)
    }

    override fun unloadAtlasArrays() {
        unloadArrays(atlasIndices)
    }

    private fun unloadArrays(toUnload: MutableList<Int>) {
        for (index in toUnload) {
            indices.remove(index)
            freeIndices += index
        }
        toUnload.clear()
    }

    override fun update(texture: Texture) = Unit

    override fun findResolution(size: Vec2i) = size
}
