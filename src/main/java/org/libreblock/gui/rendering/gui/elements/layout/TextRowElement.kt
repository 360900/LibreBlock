/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package org.libreblock.gui.rendering.gui.elements.layout

import de.bixilon.kmath.vec.vec2.f.Vec2f
import kotlin.math.floor
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** One line of text in a [ScrollListElement], picked by a click or by Enter or Space while focused. */
class TextRowElement(
    guiRenderer: GUIRenderer,
    text: Any,
    val value: Any?,
    private val onSelect: (TextRowElement) -> Unit,
) : Element(guiRenderer), WidgetRow, NarratableWidget {
    private val background = ColorElement(guiRenderer, Vec2f.EMPTY, NORMAL_COLOR)
    val textElement = TextElement(guiRenderer, text, background = null, parent = this)

    override val widgets: List<Element> get() = listOf(this)
    override val rowKey: Any? get() = value

    var selected = false
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }

    private var hovered = false
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }

    private var focused = false

    override val canFocus get() = true

    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = value
            textElement.prefMaxSize = Vec2f(value.x - PADDING * 2, ROW_HEIGHT)
            cacheUpToDate = false
        }

    init {
        size = Vec2f(0.0f, ROW_HEIGHT)
    }

    override fun widgetAt(position: Vec2f) = this

    override fun narrate(output: NarrationOutput, focused: Boolean) {
        val text = textElement.chatComponent.plain
        WidgetNarration.button(output, if (selected) RowNarration.select(output, text) else text, true, focused)
    }

    override fun forceSilentApply() {
        background.size = Vec2f(size.x, ROW_HEIGHT)
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val highlighted = guiRenderer.widgetInput.isHighlighted(hovered, focused)
        background.color = if (selected) SELECTED_COLOR else if (highlighted) HIGHLIGHTED_COLOR else NORMAL_COLOR
        background.render(offset, consumer, options)
        if (highlighted && focused) {
            for ((position, size) in listOf(
                Vec2f.EMPTY to Vec2f(size.x, 1.0f), Vec2f(0.0f, ROW_HEIGHT - 1.0f) to Vec2f(size.x, 1.0f),
                Vec2f(0.0f, 1.0f) to Vec2f(1.0f, ROW_HEIGHT - 2.0f), Vec2f(size.x - 1.0f, 1.0f) to Vec2f(1.0f, ROW_HEIGHT - 2.0f),
            )) ColorElement(guiRenderer, size, OUTLINE_COLOR).render(offset + position, consumer, options)
        }
        textElement.render(offset + Vec2f(PADDING, floor((ROW_HEIGHT - textElement.size.y) / 2.0f)), consumer, options)
    }

    override fun onFocusChange(focused: Boolean) {
        this.focused = focused
        cacheUpToDate = false
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) onSelect(this)
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE || (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_KP_ENTER && key != KeyCodes.KEY_SPACE)) return false
        onSelect(this)
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        guiRenderer.requestCursor(this, CursorShapes.HAND)
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        guiRenderer.releaseCursor(this)
        return true
    }

    companion object {
        const val ROW_HEIGHT = 22.0f
        private const val PADDING = 4.0f

        private val NORMAL_COLOR = RGBAColor(0, 0, 0, 60)
        private val HIGHLIGHTED_COLOR = RGBAColor(0, 0, 0, 120)
        private val SELECTED_COLOR = RGBAColor(255, 255, 255, 60)
        private val OUTLINE_COLOR = RGBAColor(255, 255, 255, 255)
    }
}
