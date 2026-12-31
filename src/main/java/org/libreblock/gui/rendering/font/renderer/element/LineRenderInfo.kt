/*
 * LibreBlock
 * Copyright (C) 2021 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.font.renderer.element

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.text.TextLayout

data class LineRenderInfo(
    val text: BaseComponent = BaseComponent(),
    var width: Float = 0.0f,
) {
    /** From where to where the glyphs can be hit, from the text top of the line */
    private var top = Float.POSITIVE_INFINITY
    private var bottom = Float.NEGATIVE_INFINITY

    /** The drawn bounds of the line at the origin, stored with the layout once a hit test asks for them */
    @Volatile
    private var bounds: TextLayout.Bounds? = null

    /** Adds the [reach] of a glyph of the layout */
    fun extend(reach: TextLayout.Reach) {
        top = minOf(top, reach.top)
        bottom = maxOf(bottom, reach.bottom)
    }

    /** Whether a glyph can be hit at [y] from the text top of the line */
    fun reaches(y: Float) = y >= top && y < bottom

    fun bounds(fonts: FontManager, properties: TextRenderProperties): TextLayout.Bounds {
        bounds?.let { return it }
        return TextLayout.bounds(text, fonts, properties).also { bounds = it }
    }

    fun push(component: TextComponent, builder: StringBuilder) {
        text += if (component is ObjectComponent) component else component.copy(message = builder.toString()) // a sprite is one glyph
        builder.clear()
    }
}
