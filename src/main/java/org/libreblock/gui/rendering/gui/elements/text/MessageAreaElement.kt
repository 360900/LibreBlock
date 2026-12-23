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

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.background.TextBackground
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.BarScrolled
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.marginOf
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.offset

/**
 * A message shown in a text area box (ui/widgets "Text widgets", scrolling text area): it takes keyboard focus,
 * narrates as its text alone and draws the highlighted text field sprite while highlighted, which is its only focus cue.
 * The box leaves [space] free of the screen's width and height for its other rows, and with [fill] takes all of that width;
 * a longer text scrolls in it, with the bar right of the box.
 */
class MessageAreaElement(guiRenderer: GUIRenderer, text: ChatComponent, private val space: Int = SCREEN_SPACE, private val fill: Boolean = false) : TextElement(guiRenderer, text, background = PADDED, properties = PROPERTIES), BarScrolled, NarratableWidget {
    private val scroll = ScrollArea(0, 0, 0, 0, step = PROPERTIES.lineHeight.toDouble())
    override val bar = ListScrollBar(guiRenderer, ::area) { cacheUpToDate = false }

    private val textSize get() = super.size

    /** The box with the scroll bar column when the text scrolls. */
    override var size: Vec2f
        get() {
            val area = area()
            return Vec2f(area.barX + if (area.canScroll) area.barWidth else 0, area.height)
        }
        set(value) {
            silentApply()
        }

    /** The scroll area for the current text and screen size. */
    private fun area(): ScrollArea {
        val text = textSize
        scroll.barX = if (fill) maxOf(guiRenderer.scaledSize.x.toInt() - space, 1) else text.x.toInt()
        scroll.contentHeight = text.y.toInt()
        scroll.height = minOf(scroll.contentHeight, maxOf(guiRenderer.scaledSize.y.toInt() - space, MIN_HEIGHT))
        scroll.amount = scroll.amount
        return scroll
    }

    /** The text wraps in the box's width; its height is that of all lines. */
    override fun applyMaxSize(max: MVec2f) {
        super.applyMaxSize(max)
        max.x = minOf(max.x, maxOf(guiRenderer.scaledSize.x - space, 1.0f))
        max.y = Float.MAX_VALUE
    }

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
        val area = area()
        val canvas = ScreenCanvas(guiRenderer, position, consumer, options)
        canvas.sprite(sprite(drawnHighlighted), 0, 0, area.barX, area.height)
        val clipped = consumer.scissor(position.x + 1, position.y + 1, position.x + area.barX - 1, position.y + area.height - 1)
        super.forceRender(offset - Vec2f(0.0f, area.amount.toFloat()), clipped, options)
        bar.draw(canvas.hud)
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

    private fun scrolled(position: Vec2f) = position + Vec2f(0.0f, area().amount.toFloat())

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE || !area().key(WidgetKeys.fromKeyCode(key).physical)) return false
        cacheUpToDate = false
        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!area().wheel(scrollOffset.y.toDouble())) return false
        cacheUpToDate = false
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action == MouseActions.PRESS && bar.press(position, button)) return true
        return super.onMouseAction(scrolled(position), button, action, count)
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        super.onMouseEnter(scrolled(position), absolute)
        bar.move(position)
        refresh()
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        super.onMouseMove(scrolled(position), absolute)
        bar.move(position)
        refresh()
        return true
    }

    override fun onMouseLeave(): Boolean {
        super.onMouseLeave()
        bar.leave()
        refresh()
        return true
    }

    override fun onClose() {
        super.onClose()
        bar.release()
        bar.leave()
    }

    private companion object {
        const val PADDING = 4.0f
        /** What the box leaves free of the screen's width and height: 100 around the message and its padding of 12 on both sides. */
        const val SCREEN_SPACE = 100 + 2 * 12
        const val MIN_HEIGHT = 9 + 2 * PADDING.toInt()
        private val PROPERTIES = TextRenderProperties(charSpacing = CharSpacing(top = 0.0f, bottom = 1.0f))
        private val PADDED = TextBackground(Colors.TRANSPARENT, marginOf(PADDING, PADDING, PADDING, PADDING))

        private fun sprite(highlighted: Boolean) = if (highlighted) "widget/text_field_highlighted" else "widget/text_field"
    }
}
