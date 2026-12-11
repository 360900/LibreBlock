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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.BOLD_OFFSET
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.SHADOW_OFFSET
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer

interface CodePointRenderer {
    val advance: Float
    val boldOffset: Float get() = BOLD_OFFSET
    val shadowOffset: Float get() = SHADOW_OFFSET
    val isSprite: Boolean get() = false
    val leftBearing: Float get() = 0.0f
    val topOffset: Float get() = 0.0f
    val quadWidth: Float get() = 0.0f
    val quadHeight: Float get() = 0.0f

    fun getAdvance(bold: Boolean): Float = if (bold) advance + boldOffset else advance

    /**
     * Draws the glyph with its pen at [position] (x) and the text top (y).
     * [shadow] is the shadow color, or null for no shadow.
     */
    fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?)
}
