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

package org.libreblock.gui.rendering.gui.gui.screen.menu.world

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.ButtonWidgets

/** A button whose tooltip may change while it is shown (ui/widgets statement 94). */
open class TooltipButtonElement(guiRenderer: GUIRenderer, text: Any, width: Int, height: Int = ButtonWidgets.HEIGHT, onSubmit: () -> Unit) : ButtonElement(guiRenderer, text, onSubmit = onSubmit) {
    private var popper: TextPopper? = null
    private var entered: Pair<Vec2f, Vec2f>? = null
    var tooltip: ChatComponent? = null
        set(value) {
            if (field?.message == value?.message) return
            field = value
            hide()
            show()
        }

    init {
        size = Vec2f(width, height)
        tooltipNarration = { tooltip?.plain }
    }

    private fun show() {
        val tooltip = tooltip ?: return
        val (position, absolute) = entered ?: return
        if (popper == null) popper = TextPopper(guiRenderer, absolute, tooltip, widget = Popper.widget(this, position, absolute)).apply { show() }
    }

    private fun hide() {
        popper?.let { guiRenderer.popper -= it }
        popper = null
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        entered = Pair(position, absolute)
        show()
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        entered = null
        hide()
        return super.onMouseLeave()
    }
}

/** The 20 × 20 lock button (ui/widgets statement 37); its label is only narrated. */
class LockButtonElement(guiRenderer: GUIRenderer, private val narration: (Boolean) -> ChatComponent, onSubmit: () -> Unit) : ButtonElement(guiRenderer, "", onSubmit = onSubmit) {
    var locked = false
        set(value) {
            field = value
            textElement.text = narration(value)
            cacheUpToDate = false
        }

    init {
        locked = false
        size = Vec2f(ButtonWidgets.HEIGHT, ButtonWidgets.HEIGHT)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        ScreenCanvas(guiRenderer, offset, consumer, options).sprite(ButtonWidgets.lock(locked, !disabled, hovered).path, 0, 0, ButtonWidgets.HEIGHT, ButtonWidgets.HEIGHT)
    }
}
