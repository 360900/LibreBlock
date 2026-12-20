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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.array.font.FontCompressions
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.WeakHashMap

class DummyFontTextureArray(context: RenderContext) : FontTextureArray(context, GlyphAtlas.PAGE_SIZE, FontCompressions.NONE) {
    override val index = context.system.textureUnits.allocate()

    /** The pixels of the uploaded colour pages, as the GPU would hold them */
    private val layers = WeakHashMap<Texture, RGBA8Buffer>()

    override fun read(page: Texture): RGBA8Buffer? = synchronized(layers) { layers[page]?.copy() }

    override fun upload(pages: List<Texture>) {
        synchronized(layers) {
            layers.clear()
            for (texture in pages) {
                val data: TextureData? = texture.data
                (data?.buffer as? RGBA8Buffer)?.let { layers[texture] = it.copy() }
            }
        }
        for (texture in pages) {
            texture.renderData = DummyTextureRenderData
            if (texture.loader !is DummyTextureLoader) continue
            texture.state = TextureStates.LOADED
        }
    }

    override fun load(latch: AbstractLatch?) {
    }

    override fun place(page: Texture, array: Int, layer: Int, uvEnd: Vec2f?) {
        page.renderData = DummyTextureRenderData
    }

    override fun assign(page: Texture, layer: Int, uvEnd: Vec2f?) {
        page.renderData = DummyTextureRenderData
    }

    /** The layers added for glyph pages and the layers uploads were written to, in order */
    val added = mutableListOf<Int>()
    val written = mutableListOf<Int>()

    override fun add(layer: Int) {
        added += layer
    }

    override fun write(layer: Int, x: Int, y: Int, glyph: TextureBuffer) {
        written += layer
    }


    override fun use(shader: TextureShader, name: String) {
    }
}
