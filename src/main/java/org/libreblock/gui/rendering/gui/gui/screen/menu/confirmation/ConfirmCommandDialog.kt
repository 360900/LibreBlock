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

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import org.libreblock.commands.arguments.UnattendedCommandOutcome
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.util.system.SystemUtil

/** Rule 13: Confirmation screen for unattended commands. */
class ConfirmCommandDialog(
    guiRenderer: GUIRenderer,
    val outcome: UnattendedCommandOutcome.Confirm,
    followUp: (() -> Unit)? = null,
) : ChatConfirmScreen(
    guiRenderer,
    tr(guiRenderer, outcome.titleKey),
    tr(guiRenderer, outcome.messageKey, TextComponent(outcome.command).color(ChatColors.YELLOW)),
    null,
    COMMAND_BUTTON_WIDTH,
    listOf(accept(guiRenderer, outcome, followUp), tr(guiRenderer, outcome.cancelButtonKey) to { guiRenderer.gui.pop() }),
) {

    private companion object {
        fun tr(guiRenderer: GUIRenderer, key: String, vararg args: Any?): ChatComponent {
            val language = guiRenderer.context.session?.language ?: return TextComponent(key)
            return language.forceTranslate(minecraft(key), *args)
        }

        fun accept(guiRenderer: GUIRenderer, outcome: UnattendedCommandOutcome.Confirm, followUp: (() -> Unit)?): Pair<ChatComponent, () -> Unit> = when (val button = outcome.primaryButton) {
            is UnattendedCommandOutcome.Confirm.PrimaryButton.RunCommand -> tr(guiRenderer, button.key) to {
                guiRenderer.context.requireSession().secureChat.sendUnsignedCommand(outcome.command)
                guiRenderer.gui.pop()
                followUp?.invoke()
            }

            is UnattendedCommandOutcome.Confirm.PrimaryButton.SuggestCommand -> tr(guiRenderer, button.key) to {
                guiRenderer.gui.pop()
                ChatElement.suggest(guiRenderer, outcome.command)
            }

            is UnattendedCommandOutcome.Confirm.PrimaryButton.CopyToClipboard -> tr(guiRenderer, "chat.copy") to {
                SystemUtil.api?.setClipboard(button.copyText)
                guiRenderer.gui.pop()
                followUp?.invoke()
            }
        }
    }
}
