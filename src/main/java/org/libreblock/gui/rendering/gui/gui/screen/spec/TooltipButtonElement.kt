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
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper

/** A text button showing [tooltip] while hovered, also when inactive (ui/widgets "Tooltips"). */
class TooltipButtonElement(guiRenderer: GUIRenderer, text: Any, tooltip: ChatComponent?, onSubmit: () -> Unit) : ButtonElement(guiRenderer, text, onSubmit = onSubmit) {
    private var popper: TextPopper? = null
    var tooltip: ChatComponent? = tooltip
        set(value) {
            field = value
            tooltipNarration = { value?.plain }
            val current = popper ?: return
            if (value == null) {
                guiRenderer.popper -= current
                popper = null
            } else {
                current.updateText(value)
            }
        }

    init {
        tooltipNarration = { tooltip?.plain }
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        val tooltip = tooltip
        if (tooltip != null && popper == null) popper = TextPopper(guiRenderer, absolute, tooltip, widget = Popper.widget(this, position, absolute)).apply { show() }
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        popper?.let { guiRenderer.popper -= it }
        popper = null
        return super.onMouseLeave()
    }
}
