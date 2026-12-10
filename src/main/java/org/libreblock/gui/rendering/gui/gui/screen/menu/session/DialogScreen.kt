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
package org.libreblock.gui.rendering.gui.gui.screen.menu.session

import org.libreblock.data.dialog.Dialog
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogButton
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.util.system.SystemUtil

class DialogScreen(
    guiRenderer: GUIRenderer,
    val dialog: Dialog,
) : Menu(guiRenderer) {

    init {
        this += TextElement(guiRenderer, dialog.title, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        for (body in dialog.body) {
            this += TextElement(guiRenderer, body, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        }
        this += SpacerElement(guiRenderer, de.bixilon.kmath.vec.vec2.f.Vec2f(0.0f, 10.0f))
        for (button in dialog.buttons) {
            this += ButtonElement(guiRenderer, button.label) { click(button) }
        }
        for (dialog in dialog.choices) {
            this += ButtonElement(guiRenderer, dialog.title) { open(guiRenderer, dialog) }
        }
    }

    private fun click(button: DialogButton) {
        when (val action = button.action) {
            null -> guiRenderer.gui.pop()
            is DialogAction.ShowDialog -> open(guiRenderer, action.dialog)
            is DialogAction.OpenURL -> SystemUtil.api?.openURL(action.url.toURL())
            else -> guiRenderer.gui.pop()
        }
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, dialog: Dialog) {
            guiRenderer.gui.push(DialogScreen(guiRenderer, dialog))
        }
    }
}
