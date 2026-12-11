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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement

/** A command from a dialog or click event that needs a signature (spec protocol/secure-chat statement 17). */
class SignatureRequiredDialog(
    guiRenderer: GUIRenderer,
    val command: String,
) : AbstractConfirmationMenu(
    guiRenderer, guiRenderer.context.requireSession().language.forceTranslate(minecraft("multiplayer.confirm_command.signature_required"), command),
    "",
) {

    override fun createButtons(): Array<ButtonElement> {
        val chat = ButtonElement(guiRenderer, "Put in chat") {
            close()
            ChatElement.open(guiRenderer, "/$command")
        }
        return if (guiRenderer.context.requireSession().commands != null) arrayOf(chat, createCopyToClipboardButton("/$command")) else arrayOf(createCopyToClipboardButton("/$command"))
    }

    init {
        initButtons()
    }
}
