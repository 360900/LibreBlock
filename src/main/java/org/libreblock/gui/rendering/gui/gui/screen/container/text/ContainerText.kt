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

package org.libreblock.gui.rendering.gui.gui.screen.container.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasArea
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

class ContainerText(
    var text: TextElement,
    private var offset: Vec2f = Vec2f.EMPTY,
) {
    fun render(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        text.render(offset + this.offset, consumer, options)
    }


    companion object {
        private val DEFAULT_TEXT_COLOR = ChatColors.DARK_GRAY

        fun of(guiRenderer: GUIRenderer, area: AtlasArea?, text: ChatComponent?): ContainerText? {
            if (area == null || text == null) {
                return null
            }
            text.setFallbackColor(DEFAULT_TEXT_COLOR)
            val textElement = TextElement(guiRenderer, text, background = null, properties = TextRenderProperties(shadow = false))
            textElement.prefMaxSize = area.size

            return ContainerText(textElement, area.start)
        }

        fun createInventoryTitle(guiRenderer: GUIRenderer, area: AtlasArea?): ContainerText? {
            return of(guiRenderer, area, TextComponent("Inventory")) // ToDo: translations
        }
    }
}
