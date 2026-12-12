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

package org.libreblock.gui.rendering.gui.gui.elements.input.node

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper

class NodeErrorElement(guiRenderer: GUIRenderer, position: Vec2f) : TextPopper(guiRenderer, position, ChatComponent.EMPTY, tooltip = false) {
    var error: Throwable? = null
        set(value) {
            if (field == value) {
                return
            }
            visible = value != null
            value?.let { updateError(it.message) }

            field = value
        }

    var usageLines: List<ChatComponent> = emptyList()
        set(value) {
            if (field == value) return
            field = value
            if (value.isEmpty()) {
                visible = false
                return
            }
            val combined = BaseComponent()
            value.forEachIndexed { index, line ->
                if (index > 0) combined += "\n"
                combined += line
            }
            this.textElement.text = combined
            forceSilentApply()
            visible = true
        }

    var visible: Boolean = false
        set(value) {
            if (field == value) {
                return
            }
            if (value) {
                guiRenderer.popper.add(this)
            } else {
                guiRenderer.popper.remove(this)
            }
            field = value
        }

    override val tooltipSprites: Pair<String, String>? get() = null

    init {
        trackMouse = false
    }

    override fun place(window: Vec2f) = above(window)

    private fun updateError(message: String?) {
        this.textElement.text = TextComponent(message).color(ChatColors.RED)
        forceSilentApply()
    }

    override fun onClose() {
        visible = false
    }
}
