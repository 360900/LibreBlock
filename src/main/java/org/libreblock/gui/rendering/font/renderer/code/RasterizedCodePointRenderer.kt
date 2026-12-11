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

package org.libreblock.gui.rendering.font.renderer.code

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.BOLD_GROW
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.ITALIC_OFFSET
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.ITALIC_SHEAR
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.LAYER_BOLD
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.LAYER_MAIN
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

interface RasterizedCodePointRenderer : CodePointRenderer {
    val texture: Texture

    val uvStart: Vec2f
    val uvEnd: Vec2f

    override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val y = position.y + properties.charSpacing.top * scale
        if (shadow != null) {
            val offset = shadowOffset * scale
            renderCopies(position.x + offset, y + offset, shadow, bold, italic, scale, 0.0f, consumer, options)
        }
        renderCopies(position.x, y, color, bold, italic, scale, if (shadow != null) LAYER_MAIN else 0.0f, consumer, options)
    }

    private fun renderCopies(x: Float, y: Float, color: RGBAColor, bold: Boolean, italic: Boolean, scale: Float, layer: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val bold = bold && !isSprite
        val grow = if (bold) BOLD_GROW else 0.0f
        val top = topOffset - grow
        val bottom = topOffset + quadHeight + grow
        val left = x + (leftBearing - grow) * scale
        val right = x + (leftBearing + quadWidth + grow) * scale
        val topShift = if (italic && !isSprite) (ITALIC_OFFSET - ITALIC_SHEAR * top) * scale else 0.0f
        val bottomShift = if (italic && !isSprite) (ITALIC_OFFSET - ITALIC_SHEAR * bottom) * scale else 0.0f

        consumer.layer(layer)
        consumer.addChar(Vec2f(left, y + top * scale), Vec2f(right, y + bottom * scale), texture, uvStart, uvEnd, topShift, bottomShift, color, options)
        if (!bold) return
        val offset = boldOffset * scale
        consumer.layer(layer + LAYER_BOLD)
        consumer.addChar(Vec2f(left + offset, y + top * scale), Vec2f(right + offset, y + bottom * scale), texture, uvStart, uvEnd, topShift, bottomShift, color, options)
    }
}
