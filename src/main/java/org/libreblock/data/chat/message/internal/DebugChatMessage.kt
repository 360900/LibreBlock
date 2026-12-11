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

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors

/** Debug feedback of spec ui/debug-overlay, Behavior 6.4: a yellow bold prefix, red bold for crash warnings. */
class DebugChatMessage(message: ChatComponent, warning: Boolean = false) : InternalChatMessage(BaseComponent(if (warning) WARNING else PREFIX, ChatComponent.of(message).apply { this.setFallbackColor(ChatColors.WHITE) })) {

    companion object {
        const val PREFIX = "§e§l[Debug]:§r "
        const val WARNING = "§c§l[Debug]:§r "
    }
}
