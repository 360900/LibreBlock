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
import org.libreblock.gui.rendering.system.base.texture.texture.TextureRenderData
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV

/** Glyph atlases for unit tests, whose pages belong to a font texture array without a GPU */
object TestGlyphAtlas {

    /** Runs [action] with an atlas of a new array, on a thread that counts as its render thread so page changes apply at once */
    fun <T> with(action: (DynamicGlyphAtlas) -> T): T {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        return Rendering.runInContext(context) { action(DynamicGlyphAtlas(PageArray(context))) }
    }

    private class PageArray(context: RenderContext) : FontTextureArray(context, 1024, FontCompressions.NONE) {
        override val index get() = 0
        override val pageSize get() = GlyphAtlas.MAX_GLYPH_SIZE

        override fun upload(pages: List<Texture>) = Unit
        override fun load(latch: AbstractLatch?) = Unit
        override fun use(shader: TextureShader, name: String) = Unit
        override fun add(layer: Int) = Unit
        override fun write(layer: Int, x: Int, y: Int, glyph: TextureBuffer) = Unit

        override fun assign(page: Texture, layer: Int) {
            page.renderData = Layer
        }
    }

    /** The layer of a page, with uvs as they are */
    private object Layer : TextureRenderData {
        override val shaderTextureId = 0

        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: PackedUV) = uv
    }
}
