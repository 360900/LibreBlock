/*
 * LibreBlock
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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarratableRow
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** A 36 px row of the server list (spec ui/multiplayer-realms sections 2.4 and 5); content sits 2 px inside the row. */
abstract class ServerListEntry(
    guiRenderer: GUIRenderer,
    protected val screen: MultiplayerScreen,
) : Element(guiRenderer), NarratableRow {
    private var tooltip: Pair<ChatComponent, TextPopper>? = null
    protected var mouse: Vec2f? = null
        private set

    var selected = false
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }

    override val canFocus get() = true

    override val rowSelected get() = selected
    override val rowHovered get() = mouse != null

    open val joinable get() = true

    init {
        size = Vec2f(0.0f, ROW_HEIGHT)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    protected fun text(text: Any, color: Int, alignment: HorizontalAlignments = HorizontalAlignments.LEFT): TextElement = TextElement(guiRenderer, text, background = null, parent = this, properties = TextRenderProperties(alignment, charSpacing = LINE, fallbackColor = argb(color)))

    /** The selection outline: white while the list is focused, else grey, and grey for the row the list finds hovered this frame. */
    protected fun renderBackground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val list = parent as? ScrollListElement
        val outline = when {
            selected -> if (list?.focused == true) WHITE else GRAY
            list?.hovered === this -> GRAY
            else -> return
        }
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        canvas.fill(0, 0, size.x.toInt(), ROW_HEIGHT.toInt(), outline)
        canvas.fill(1, 1, size.x.toInt() - 1, ROW_HEIGHT.toInt() - 1, BLACK)
    }

    open fun click(position: Vec2f, count: Int): Boolean = false

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return true
        screen.select(this)
        if (click(position - CONTENT, count)) return true
        if (count >= 2 && joinable) screen.join(this)
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = position
        cacheUpToDate = false
        updateTooltip(tooltip(position - CONTENT))
        return true
    }

    override fun onMouseLeave(): Boolean {
        mouse = null
        cacheUpToDate = false
        updateTooltip(null)
        return true
    }

    override fun onClose() {
        onMouseLeave()
    }

    protected open fun tooltip(position: Vec2f): ChatComponent? = null

    private fun updateTooltip(text: ChatComponent?) {
        if (text?.message == tooltip?.first?.message) return
        tooltip?.second?.hide()
        tooltip = null
        text ?: return
        tooltip = Pair(text, TextPopper(guiRenderer, guiRenderer.currentMousePosition, text).apply { show() })
    }

    companion object {
        const val ROW_HEIGHT = 36.0f
        /** 9 px lines with the glyph top at the drawn y (statement 5.1). */
        val LINE = CharSpacing(top = 0.0f, bottom = 1.0f)
        const val ROW_WIDTH = 305
        val CONTENT = Vec2f(2.0f, 2.0f)
        const val WHITE = 0xFFFFFFFF.toInt()
        const val GRAY = 0xFF808080.toInt()
        const val BLACK = 0xFF000000.toInt()

        fun argb(color: Int) = RGBAColor(color ushr 16 and 0xFF, color ushr 8 and 0xFF, color and 0xFF, color ushr 24 and 0xFF)
    }
}
