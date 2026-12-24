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

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import org.libreblock.client.Client
import org.libreblock.data.chat.signature.SigningChoices
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/** Asks whether to sign chat on a server that wants signed chat while Sign Chat Messages is off; closing it without an answer gives [answer] null. */
class SignChatScreen(
    guiRenderer: GUIRenderer,
    private val answer: (SigningChoices?) -> Unit,
) : ChatConfirmScreen(
    guiRenderer,
    ScreenText.tr(guiRenderer.context, "menu.chat.signing.title"),
    ScreenText.tr(guiRenderer.context, "menu.chat.signing.message"),
    null,
    LINK_BUTTON_WIDTH,
    SigningChoices.entries.map { choice -> ScreenText.tr(guiRenderer.context, "menu.chat.signing.${choice.name.lowercase()}") to { } },
) {
    private var answered = false

    init {
        for ((button, choice) in buttons.zip(SigningChoices.entries)) {
            button.onSubmit = {
                answered = true
                guiRenderer.gui.pop()
                answer(choice)
            }
        }
    }

    override fun onClose() {
        super.onClose()
        if (!answered) answer(null)
        answered = true
    }

    companion object {

        /** Opens the prompt after the running task, as the screen that sends a message closes only afterwards. */
        fun open(answer: (SigningChoices?) -> Unit) {
            Client.active?.openScreen { gui -> gui.context.queue += { SignChatScreen(gui, answer).show() } }
        }
    }
}
