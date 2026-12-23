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
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.renderer.code.RasterizedCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer

/** A glyph whose metrics are known; its pixels go to the atlas of [pages] when it is first drawn, and again after the atlas was cleared */
abstract class LazyGlyph(
    private val pages: GlyphPages,
    private val missing: CodePointRenderer,
) : GlyphRenderer {
    private var rendered: CodePointRenderer? = null
    private var epoch = 0

    /** Held while the glyph is rendered */
    protected abstract val lock: Any

    /** Adds the glyph to the atlas; under [lock] */
    protected abstract fun rasterize(): CodePointRenderer

    private fun rendered(): CodePointRenderer = synchronized(lock) {
        // the epoch read before adding: if the atlas is cleared meanwhile, the glyph is rendered again on its next draw
        val epoch = pages.atlas.epoch()
        rendered?.takeIf { this.epoch == epoch }?.let { return it }
        val glyph = pages.track(rasterize(), epoch)
        this.rendered = glyph
        this.epoch = epoch
        return glyph
    }

    private fun rasterized() = rendered() as? RasterizedCodePointRenderer ?: missing as RasterizedCodePointRenderer
    override val texture get() = rasterized().texture
    override val uvStart get() = rasterized().uvStart
    override val uvEnd get() = rasterized().uvEnd

    override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        rendered().render(position, properties, color, shadow, bold, italic, scale, consumer, options)
    }
}
