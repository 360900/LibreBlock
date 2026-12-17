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

package org.libreblock.gui.rendering.font.renderer.component

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer

object BaseComponentRenderer : ChatComponentRenderer<BaseComponent> {

    override fun render(offset: TextOffset, fontManager: FontManager, properties: TextRenderProperties, info: TextRenderInfo, consumer: CharVertexConsumer?, options: GUIVertexOptions?, text: BaseComponent): TextRenderResults {
        if (consumer == null || info.effects != null) return renderParts(offset, fontManager, properties, info, consumer, options, text)
        val effects = ArrayList<() -> Unit>()
        info.effects = effects
        val result = renderParts(offset, fontManager, properties, info, consumer, options, text)
        info.effects = null
        for (effect in effects) effect()
        return result
    }

    /** Draws the styled pieces of [text], at most [TextVisit.MAX_PIECES] of them */
    private fun renderParts(offset: TextOffset, fontManager: FontManager, properties: TextRenderProperties, info: TextRenderInfo, consumer: CharVertexConsumer?, options: GUIVertexOptions?, text: BaseComponent): TextRenderResults {
        var result = TextRenderResults.OK
        TextVisit.styled(text) {
            if (ChatComponentRenderer.renderVisual(offset, fontManager, properties, info, consumer, options, it) != TextRenderResults.CUT_OFF) return@styled true
            result = TextRenderResults.CUT_OFF
            false
        }
        return result
    }

    override fun calculatePrimitiveCount(text: BaseComponent): Int {
        var count = 0
        TextVisit.styled(text) {
            count += ChatComponentRenderer.calculatePrimitiveCount(it)
            true
        }
        return count
    }
}
