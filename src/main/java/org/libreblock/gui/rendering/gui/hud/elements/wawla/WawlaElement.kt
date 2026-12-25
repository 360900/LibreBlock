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

package org.libreblock.gui.rendering.gui.hud.elements.wawla

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.elements.wawla.block.WawlaBreakProgress
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import kotlin.math.ceil

/** The [rows] below each other, each from a whole GUI pixel on: a scaled text is not a whole number of them high. */
class WawlaElement(wawla: WawlaHUDElement, val rows: List<WawlaRow>) : Element(wawla.guiRenderer) {
    private val texts = rows.map { row -> TextElement(guiRenderer, row.text, background = null, properties = TextRenderProperties(scale = row.scale)).apply { prefMaxSize = Vec2f(guiRenderer.scaledSize.x - 2 * WawlaHUDElement.BACKGROUND_SIZE, -1.0f) } }

    var progress: WawlaBreakProgress? = null
        set(value) {
            if (field == value) return
            field = value
            forceSilentApply()
        }

    init {
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val offset = MVec2f(offset)
        for (text in texts) {
            text.render(offset.unsafe, consumer, options)
            offset.y += ceil(text.size.y)
        }
        progress?.render(guiRenderer, offset.unsafe, size.x, consumer, options)
    }

    override fun forceSilentApply() {
        val size = MVec2f.EMPTY

        for (text in texts) {
            val textSize = text.size
            size.x = maxOf(size.x, ceil(textSize.x))
            size.y += ceil(textSize.y)
        }
        if (progress != null) size.y += WawlaBreakProgress.HEIGHT

        this._size = size.unsafe
        cacheUpToDate = false
    }
}
