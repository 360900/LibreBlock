/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

/** Asks before running a dialog command that can not be sent as is; Back returns to the dialog */
class ConfirmCommandScreen(
    guiRenderer: GUIRenderer,
    command: String,
    message: String,
    copy: Boolean,
    confirm: () -> Unit,
) : Menu(guiRenderer) {

    init {
        this += TextElement(guiRenderer, "multiplayer.confirm_command.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f))
        this += TextElement(guiRenderer, message.i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += TextElement(guiRenderer, ChatComponent.of("/$command"), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += ButtonElement(guiRenderer, (if (copy) "multiplayer.confirm_command.copy" else "multiplayer.confirm_command.run_command").i18n()) {
            guiRenderer.gui.pop()
            confirm()
        }
        this += ButtonElement(guiRenderer, "gui.back".i18n()) { guiRenderer.gui.pop() }
    }

    companion object {
        fun open(guiRenderer: GUIRenderer, command: String, message: String, copy: Boolean, confirm: () -> Unit) {
            guiRenderer.gui.push(ConfirmCommandScreen(guiRenderer, command, message, copy, confirm))
        }
    }
}
