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
package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen

/** A confirmation screen (spec ui/screens statement 27) with two 150-wide buttons; Escape runs [onEscape]. [warning] marks the dialog warning screen. */
class DialogConfirmScreen(
    guiRenderer: GUIRenderer,
    title: ChatComponent,
    message: ChatComponent,
    buttons: List<Pair<ChatComponent, () -> Unit>>,
    val warning: Boolean = false,
    private val onEscape: () -> Unit,
) : ChatConfirmScreen(guiRenderer, title, message, null, ChatConfirmScreen.COMMAND_BUTTON_WIDTH, buttons), EscapeHandler {

    override fun onEscape() = onEscape.invoke()
}
