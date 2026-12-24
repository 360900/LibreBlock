/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys

/** A draggable scroll bar: [area] gives it at the owner's current scroll, [scroll] takes the dragged amount. */
class ListScrollBar(private val guiRenderer: GUIRenderer, private val area: () -> ScrollArea?, private val scroll: (Double) -> Unit) {
    private var grabbed: ScrollArea? = null
    private var pointer = Vec2f.EMPTY
    val dragging get() = grabbed != null

    fun draw(canvas: HudCanvas) {
        val bar = area()?.takeIf { it.canScroll } ?: return
        draw(canvas, bar)
    }

    companion object {
        /** Draws [bar]'s track and handle nine-sliced at [canvas]'s position. */
        fun draw(canvas: HudCanvas, bar: ScrollArea) {
            val screen = ScreenCanvas(canvas.gui, canvas.offset, canvas.consumer, canvas.options)
            screen.sprite("widget/scroller_background", bar.barX, bar.y, bar.barWidth, bar.height)
            screen.sprite("widget/scroller", bar.barX, bar.handleTop, bar.barWidth, bar.handleHeight)
        }
    }

    fun press(position: Vec2f, button: MouseButtons): Boolean {
        val bar = area() ?: return false
        if (button != MouseButtons.LEFT || !bar.press(position.x.toDouble(), position.y.toDouble(), WidgetKeys.MOUSE_LEFT)) return false
        grabbed = bar
        pointer = position
        return true
    }

    /** Follows the pointer; returns whether it drags the bar. */
    fun move(position: Vec2f): Boolean {
        val dy = position.y - pointer.y
        pointer = position
        guiRenderer.requestCursor(this) { (grabbed ?: area())?.cursor(pointer.x.toDouble(), pointer.y.toDouble()) }
        if (guiRenderer.widgetInput.releaseMissed) release()
        val bar = grabbed ?: return false
        if (!guiRenderer.pointerDrags) return true
        bar.drag(position.y.toDouble(), dy.toDouble())
        scroll(bar.amount)
        return true
    }

    fun release() {
        grabbed?.release()
        grabbed = null
    }

    fun leave() = guiRenderer.releaseCursor(this)
}

/** An element whose [bar] keeps the pointer while it is dragged. */
interface BarScrolled : MouseCapturing {
    val bar: ListScrollBar
    override val isCapturingMouse get() = bar.dragging

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) bar.release()
        return true
    }

    override fun onMouseMoveOutside(position: Vec2f) = bar.move(position)
}
