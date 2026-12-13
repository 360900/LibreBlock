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

package org.libreblock.gui.rendering.gui.gui.screen.menu.session

import org.libreblock.assets.pack.server.PackPrompt
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.PackTexts

/** The server pack prompt, a confirmation screen (spec ui/screens statement 27, ui/narration statement 48) */
class ResourcePackScreen(
    guiRenderer: GUIRenderer,
    val prompt: PackPrompt,
    accept: () -> Unit,
    decline: () -> Unit,
) : ConfirmScreen(
    guiRenderer, title(prompt), message(prompt),
    PackTexts.text(if (prompt.required) "gui.proceed" else "gui.yes"), PackTexts.text(if (prompt.required) "menu.disconnect" else "gui.no"),
    onAnswer = { if (it) accept() else decline() },
) {

    companion object {

        fun title(prompt: PackPrompt) = PackTexts.text(if (prompt.required) "multiplayer.requiredTexturePrompt.line1" else "multiplayer.texturePrompt.line1")

        fun message(prompt: PackPrompt): ChatComponent {
            val line = if (prompt.required) {
                TextComponent(PackTexts.text("multiplayer.requiredTexturePrompt.line2").message, color = ChatColors.YELLOW).bold()
            } else {
                PackTexts.text("multiplayer.texturePrompt.line2")
            }
            val text = prompt.text ?: return line
            return PackTexts.text("multiplayer.texturePrompt.serverPrompt", line, ChatComponent.of(text))
        }
    }
}
