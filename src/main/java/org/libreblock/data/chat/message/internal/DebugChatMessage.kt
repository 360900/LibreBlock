/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.chat.message.internal

import org.libreblock.commands.stack.print.PlayerPrintTarget
import org.libreblock.commands.stack.print.PrintTarget
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors

/** Debug feedback: a yellow bold [prefix], red bold for crash warnings. */
class DebugChatMessage(message: ChatComponent, warning: Boolean = false, prefix: String = PREFIX) : InternalChatMessage(BaseComponent((if (warning) "§c§l" else "§e§l") + "$prefix:§r ", ChatComponent.of(message).apply { this.setFallbackColor(ChatColors.WHITE) })) {

    companion object {
        /** The terminal speaks English. */
        private const val PREFIX = "[Debug]"

        /** The game's own word for it in the [language] of the chat. */
        fun prefix(language: Translator) = language.template(minecraft("debug.prefix")) ?: PREFIX

        /** The prefix for the answer of a command typed into the chat or the terminal. */
        fun prefix(print: PrintTarget) = if (print is PlayerPrintTarget) prefix(print.session.languageView) else PREFIX
    }
}
