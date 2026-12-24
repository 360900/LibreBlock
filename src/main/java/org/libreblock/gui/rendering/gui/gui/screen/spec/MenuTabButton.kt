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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes

/** A menu tab button. */
open class MenuTabButton(guiRenderer: GUIRenderer, private val text: () -> ChatComponent, private val selected: () -> Boolean, private val select: () -> Unit) : Element(guiRenderer) {
    private var hovered = false
    private var focused = false
    override val canFocus get() = true

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val width = size.x.toInt()
        val selected = selected()
        val highlighted = hovered || (focused && guiRenderer.widgetInput.inputType.isKeyboard)
        canvas.sprite(ScreenSprites[guiRenderer, "widget/tab" + (if (selected) "_selected" else "") + (if (highlighted) "_highlighted" else "")], 0.0f, 0.0f, width.toFloat(), HEIGHT.toFloat())
        if (selected) ScreenBackground.tile(canvas, ScreenSprites.MENU_BACKGROUND, 2, 2, width - 4, HEIGHT - 2, ScreenSpec.MENU_TILE)
        val textWidth = canvas.label(text(), 1, width - 1, if (selected) 0 else 3, HEIGHT, centre = width / 2)
        if (selected) {
            val underline = minOf(textWidth, width - 4)
            val left = (width - underline) / 2
            canvas.fill(left, HEIGHT - 2, left + underline, HEIGHT - 1, HudCanvas.WHITE)
        }
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) select()
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        guiRenderer.requestCursor(this, CursorShapes.HAND)
        cacheUpToDate = false
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        guiRenderer.releaseCursor(this)
        cacheUpToDate = false
        return true
    }

    override fun onFocusChange(focused: Boolean) {
        this.focused = focused
        cacheUpToDate = false
    }

    companion object {
        const val HEIGHT = 24

        /** The tab [key] selects while Control is held: that of a digit, or with Tab the next or [previous] one; null for other keys. */
        fun shortcut(key: KeyCodes, current: Int, count: Int, previous: Boolean): Int? {
            if (key == KeyCodes.KEY_TAB) return Math.floorMod(current + if (previous) -1 else 1, count)
            val digit = when (key) {
                in KeyCodes.KEY_0..KeyCodes.KEY_9 -> key.ordinal - KeyCodes.KEY_0.ordinal
                in KeyCodes.KEY_KP_0..KeyCodes.KEY_KP_9 -> key.ordinal - KeyCodes.KEY_KP_0.ordinal
                else -> return null
            }
            return minOf(Math.floorMod(digit - 1, 10), count - 1)
        }

        /** The x of the first of [count] tabs and the width of each. */
        fun bar(width: Int, count: Int): Pair<Int, Int> {
            val tabs = minOf(400, width) - 28
            return Pair(ScreenSpec.ceilEven(((width - tabs) / 2).toFloat()), ScreenSpec.ceilEven((tabs / count).toFloat()))
        }
    }
}
