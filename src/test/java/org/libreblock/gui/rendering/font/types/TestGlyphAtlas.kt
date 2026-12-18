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


package org.libreblock.gui.rendering.font.types

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.array.font.FontCompressions
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureData
import java.util.IdentityHashMap

/** Glyph atlases for unit tests, whose pages belong to a font texture array without a GPU */
object TestGlyphAtlas {

    /** Runs [action] with an atlas of a new array, on a thread that counts as its render thread, and uploads the pages it changed */
    fun <T> with(action: (DynamicGlyphAtlas) -> T): T {
        val array = array()
        return Rendering.runInContext(array.context) { action(DynamicGlyphAtlas(array)).also { array.flush() } }
    }

    /** A new array without a GPU, of [resolution] pixel layers */
    fun array(resolution: Int = GlyphAtlas.PAGE_SIZE) = PageArray(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext, resolution)

    /** Records the layers it adds and the uploads it writes */
    class PageArray(context: RenderContext, resolution: Int) : FontTextureArray(context, resolution, FontCompressions.NONE) {
        override val index get() = 0
        val added = mutableListOf<Int>()
        /** The layer of every page in the sequence of all layers, and the array and layer in it the render data of the page addresses */
        val layers = IdentityHashMap<Texture, Int>()
        val placed = IdentityHashMap<Texture, Pair<Int, Int>>()

        /** The layer, first row and pixels of every upload, in order */
        val written = mutableListOf<Triple<Int, Int, TextureBuffer>>()

        /** Places every page at its layer, as the GPU array does */
        override fun upload(pages: List<Texture>) {
            for ((layer, page) in pages.withIndex()) place(page, layer / arrayLayers, layer % arrayLayers, uvEnd(page.size, resolution))
        }

        override fun load(latch: AbstractLatch?) = Unit
        override fun use(shader: TextureShader, name: String) = Unit
        override fun add(layer: Int) {
            added += layer
        }

        override fun write(layer: Int, x: Int, y: Int, glyph: TextureBuffer) {
            written += Triple(layer, y, glyph)
        }

        /** The render data of the OpenGL array, so the uvs are transformed as on the GPU */
        override fun place(page: Texture, array: Int, layer: Int, uvEnd: Vec2f?) {
            page.renderData = OpenGlTextureData(array, layer, uvEnd)
            layers[page] = array * arrayLayers + layer
            placed[page] = array to layer
        }

        override fun assign(page: Texture, layer: Int, uvEnd: Vec2f?) = place(page, layer / arrayLayers, layer % arrayLayers, uvEnd)
    }
}
