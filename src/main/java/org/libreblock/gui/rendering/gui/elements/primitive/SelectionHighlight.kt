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

package org.libreblock.gui.rendering.gui.elements.primitive

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.TexturePart

/** Text selection (ui/widgets statement 57 step 10 and statement 66): the rectangle is inverted, unless [invert] is off, then 0xFF0000FF is added. */
object SelectionHighlight {
    val WHITE = RGBAColor(255, 255, 255, 255)
    val BLUE = RGBAColor(0, 0, 255, 255)

    fun render(white: TexturePart, start: Vec2f, size: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, invert: Boolean = true) {
        if (size.x <= 0.0f || size.y <= 0.0f) return
        val end = start + size
        if (invert) consumer.addQuad(start, end, GuiBlend.INVERT.texture(white.texture), white.uvStart, white.uvEnd, WHITE, options)
        consumer.addQuad(start, end, GuiBlend.ADD.texture(white.texture), white.uvStart, white.uvEnd, BLUE, options)
    }
}
