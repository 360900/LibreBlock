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


package org.libreblock.gui.rendering.font.renderer.code

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties

/**
 * A drawn glyph of a font provider; its quad is relative to the pen and the line top
 */
interface GlyphRenderer : AscentedCodePointRenderer {
    override val advance: Float
    val pixelWidth: Int
    val pixelHeight: Int
    val oversample: Float
    val bearingLeft: Float get() = 0.0f
    val bearingTop: Float get() = BASELINE

    val left: Float get() = bearingLeft
    val right: Float get() = bearingLeft + pixelWidth / oversample
    val top: Float get() = BASELINE - bearingTop
    val bottom: Float get() = (BASELINE - bearingTop) + pixelHeight / oversample

    override val width: Float get() = maxOf(advance - 1.0f, 0.0f)
    override val height: Float get() = pixelHeight / oversample
    override val ascent: Float get() = bearingTop

    override fun calculateWidth(scale: Float, shadow: Boolean) = layoutWidth(advance, scale, shadow)

    override fun calculateStart(properties: TextRenderProperties, base: Vec2f, scale: Float): MVec2f {
        val position = MVec2f(base)
        position.x += left * scale
        position.y += (properties.charSpacing.top + top) * scale
        return position
    }

    override fun calculateEnd(properties: TextRenderProperties, start: Vec2f, scale: Float): MVec2f {
        val position = MVec2f(start)
        position.x += (right - left) * scale
        position.y += (bottom - top) * scale
        return position
    }

    companion object {
        const val BASELINE = 7.0f
        const val MAX_ADVANCE = 32.0f

        /** The width in the layout, which adds one unit of spacing between glyphs that have no shadow */
        fun layoutWidth(advance: Float, scale: Float, shadow: Boolean) = (if (shadow) advance else advance - 1.0f) * scale

        fun CodePointRenderer.isSuspicious(): Boolean {
            val bold = advance + boldOffset
            return advance < 0.0f || advance > MAX_ADVANCE || bold < 0.0f || bold > MAX_ADVANCE
        }
    }
}
