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

package org.libreblock.gui.rendering.gui.gui.popper

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.TooltipLayout
import org.libreblock.gui.rendering.gui.widgets.TooltipPlacement
import org.libreblock.gui.rendering.util.vec.vec2.Vec2Util.isSmaller

/** A popup at [position]; with [widget], the rectangle of the widget whose plain tooltip it shows, it takes the menu placement (below or above the widget while it has keyboard focus), else it sits beside the cursor. */
abstract class Popper(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    val background: Boolean = true,
    private val widget: Rect? = null,
) : Element(guiRenderer), LayoutedElement {
    private val backgroundElement = ColorElement(guiRenderer, Vec2f.EMPTY, color = RGBAColor(10, 10, 20, 230))
    open var dead = false
    override var layoutOffset: Vec2f = EMPTY
        protected set
    var position = position
        set(value) {
            if (field == value) {
                return
            }
            field = value
            forceApply()
        }

    /** The background and frame sprites of a tooltip (ui/widgets statement 99), or null for the plain fill of other popups. */
    protected open val tooltipSprites: Pair<String, String>? get() = null

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!background) return
        val sprites = tooltipSprites ?: return backgroundElement.render(offset, consumer, options)
        val canvas = ContainerSprites.Canvas(HudCanvas(guiRenderer, offset, consumer, options))
        for (sprite in tooltip(sprites, size.x.toInt(), size.y.toInt()) { ContainerSprites.contains(guiRenderer, it) }) canvas.draw(sprite)
    }

    override fun forceSilentApply() {
        calculateLayoutOffset()
        backgroundElement.size = size
        cacheUpToDate = false
    }


    private fun calculateLayoutOffset() {
        layoutOffset = place(guiRenderer.scaledSize)
    }

    /** Tooltip placement at the mouse [position], or below or above the [widget] while it has keyboard focus (ui/widgets statement 98). */
    protected open fun place(window: Vec2f): Vec2f {
        val (x, y) = TooltipPlacement.place(position.x.toInt(), position.y.toInt(), size.x.toInt(), size.y.toInt(), window.x.toInt(), window.y.toInt(), widget, guiRenderer.widgetInput.inputType.isKeyboard)
        return Vec2f(x, y)
    }

    /** Above [position], centred and clamped to the window, `(0|0)` when it does not fit above. */
    protected fun above(window: Vec2f): Vec2f {
        val layoutOffset: MVec2f = position.mutable() - Vec2f(0.0f, size.y + POSITION_OFFSET)
        if (layoutOffset.unsafe isSmaller EMPTY) return EMPTY
        layoutOffset.x = minOf(maxOf(layoutOffset.x - size.x / 2 - POSITION_OFFSET, 0.0f), window.x - size.x)
        return layoutOffset.unsafe
    }

    fun show() {
        guiRenderer.popper += this
    }

    fun hide() {
        dead = true
    }

    companion object {
        private val EMPTY = Vec2f.EMPTY
        private const val POSITION_OFFSET = 10.0f
        val DEFAULT_SPRITES = Pair("tooltip/background", "tooltip/frame")

        /** ui/widgets statement 99: the background, then the frame, over content of [width] by [height] at the origin; a missing style sprite falls back to the default one. */
        fun tooltip(sprites: Pair<String, String>, width: Int, height: Int, loaded: (String) -> Boolean): List<Draw.Sprite> {
            val frame = TooltipLayout.frame(0, 0, width, height)
            return listOf(sprites.first.takeIf(loaded) ?: DEFAULT_SPRITES.first, sprites.second.takeIf(loaded) ?: DEFAULT_SPRITES.second).map { Draw.Sprite(it, frame.x, frame.y, frame.width, frame.height) }
        }

        /** Window rectangle of [element], hovered at [position] in its own space with the mouse at [absolute]. */
        fun widget(element: Element, position: Vec2f, absolute: Vec2f) = Rect((absolute.x - position.x).toInt(), (absolute.y - position.y).toInt(), element.size.x.toInt(), element.size.y.toInt())
    }
}
