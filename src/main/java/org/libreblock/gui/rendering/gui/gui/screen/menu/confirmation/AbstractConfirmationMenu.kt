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

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.util.system.SystemUtil

abstract class AbstractConfirmationMenu(
    guiRenderer: GUIRenderer,
    private val text: Any,
    private val subtext: Any,
) : Menu(guiRenderer) {

    protected abstract fun createButtons(): Array<ButtonElement>

    override val narrationTitle get() = WidgetNarration.join(ChatComponent.of(text).plain, ChatComponent.of(subtext).plain)

    fun close() {
        guiRenderer.gui.pop()
    }

    fun show() {
        guiRenderer.gui.push(this)
    }

    protected fun createCopyToClipboardButton(text: String): ButtonElement {
        return ButtonElement(guiRenderer, "Copy to clipboard") {
            SystemUtil.api?.setClipboard(text)
            close()
        }
    }

    protected fun initButtons() {
        add(TextElement(guiRenderer, text, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f)))
        add(TextElement(guiRenderer, subtext, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER)))
        add(SpacerElement(guiRenderer, Vec2f(0, 30)))

        for (button in createButtons()) {
            add(button)
        }

        add(ButtonElement(guiRenderer, "Cancel") {
            close()
        })
    }

    companion object {
        val VALUE_COLOR = ChatColors.BLUE
    }
}
