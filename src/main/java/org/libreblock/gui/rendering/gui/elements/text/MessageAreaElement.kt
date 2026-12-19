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

package org.libreblock.gui.rendering.gui.elements.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.background.TextBackground
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.marginOf
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.offset

/**
 * A message shown in a text area box (ui/widgets "Text widgets", scrolling text area): it takes keyboard focus,
 * narrates as its text alone and draws the highlighted text field sprite while highlighted, which is its only focus cue.
 */
class MessageAreaElement(guiRenderer: GUIRenderer, text: ChatComponent) : TextElement(guiRenderer, text, background = PADDED), NarratableWidget {
    private var focused = false
        set(value) {
            if (field == value) return
            field = value
            cacheUpToDate = false
        }
    /** Where the box was last drawn, in the pointer's coordinates; null before it was drawn. */
    private var drawnAt: Vec2f? = null
    private var drawnHighlighted = false

    /**
     * Whether the pointer is over the box where it was last drawn. It is derived from the pointer position each time
     * rather than tracked from enter, move and leave events: a menu passes no moves in a keyboard mode, so the pointer
     * can leave the box without this element hearing of it before a press or the wheel returns to mouse mode.
     */
    private val hovered: Boolean
        get() {
            val origin = drawnAt ?: return false
            val input = guiRenderer.widgetInput
            val x = input.mouseX.toFloat() - origin.x
            val y = input.mouseY.toFloat() - origin.y
            return x >= 0.0f && y >= 0.0f && x < size.x && y < size.y
        }

    /** Hovered in mouse mode, focused in a keyboard mode, never with no input type. */
    private val highlighted get() = guiRenderer.widgetInput.isHighlighted(hovered, focused)

    override val canFocus get() = true

    override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.text(output, chatComponent.plain)

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val position = offset + margin.offset
        drawnAt = position
        drawnHighlighted = highlighted
        ScreenCanvas(guiRenderer, position, consumer, options).sprite(sprite(drawnHighlighted), 0, 0, size.x.toInt(), size.y.toInt())
        super.forceRender(offset, consumer, options)
    }

    private fun refresh() {
        if (highlighted != drawnHighlighted) cacheUpToDate = false
    }

    /** The input type and the pointer change without an event reaching this element, so a stale sprite is redrawn here. */
    override fun tick() {
        refresh()
        super.tick()
    }

    override fun onFocusChange(focused: Boolean) {
        this.focused = focused
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        super.onMouseEnter(position, absolute)
        refresh()
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        super.onMouseMove(position, absolute)
        refresh()
        return true
    }

    override fun onMouseLeave(): Boolean {
        super.onMouseLeave()
        refresh()
        return true
    }

    private companion object {
        const val PADDING = 4.0f
        private val PADDED = TextBackground(Colors.TRANSPARENT, marginOf(PADDING, PADDING, PADDING, PADDING))

        private fun sprite(highlighted: Boolean) = if (highlighted) "widget/text_field_highlighted" else "widget/text_field"
    }
}
