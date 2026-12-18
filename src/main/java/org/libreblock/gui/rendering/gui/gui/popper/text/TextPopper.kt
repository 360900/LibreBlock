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

package org.libreblock.gui.rendering.gui.gui.popper.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FontProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.MouseTrackedPopper
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.TooltipLayout

/** A text tooltip. As a [tooltip] its lines are 10 pixels high from the top of the content, which is 2 pixels lower than their sum (ui/widgets statements 97 and 99). */
open class TextPopper(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    text: Any,
    maxWidth: Int = -1,
    widget: Rect? = null,
    private val tooltip: Boolean = true,
) : MouseTrackedPopper(guiRenderer, position, widget = widget) {
    protected val textElement = TextElement(guiRenderer, text, background = null, parent = this, properties = if (tooltip) LINES else TextRenderProperties.DEFAULT)
    override val tooltipSprites: Pair<String, String>? get() = DEFAULT_SPRITES

    /** The width the text wraps at, or 0 or less when it does not wrap. */
    val wrap = if (maxWidth <= 0 && widget != null) TooltipLayout.WRAP else maxWidth

    init {
        if (wrap > 0) textElement.prefMaxSize = Vec2f(wrap.toFloat(), -1.0f)
        forceSilentApply()
    }

    fun updateText(text: Any) {
        textElement.text = text
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        textElement.render(offset, consumer, options)
    }

    override fun forceSilentApply() {
        recalculateSize()
        super.forceSilentApply()
    }

    override fun onChildChange(child: Element) {
        recalculateSize()
    }

    private fun recalculateSize() {
        val text = textElement.size
        size = if (tooltip) Vec2f(text.x, maxOf(text.y - TooltipLayout.EXTRA_SPACE, 0.0f)) else text
    }

    companion object {
        private val LINES = TextRenderProperties(charSpacing = CharSpacing(top = 0.0f, bottom = TooltipLayout.LINE_HEIGHT - FontProperties.CHAR_BASE_HEIGHT.toFloat()))
    }
}
