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

package org.libreblock.data.chat

import org.libreblock.data.text.ChatComponent
import java.time.Duration
import java.time.Instant

/** Trust of a player chat message on release (spec ui/chat statement 4b). */
enum class ChatTrust {
    SECURE,
    MODIFIED,
    NOT_SECURE,
    ;

    companion object {
        val EXPIRY: Duration = Duration.ofMinutes(7)

        fun evaluate(integratedOwn: Boolean, signed: Boolean, arrival: Instant, timestamp: Instant, decorated: ChatComponent, text: String, unsigned: ChatComponent?): ChatTrust {
            if (integratedOwn) return SECURE
            if (!signed || arrival.isAfter(timestamp.plus(EXPIRY))) return NOT_SECURE
            if (text !in ChatText.raw(decorated)) return MODIFIED
            if (unsigned != null && ChatText.usesCustomFont(unsigned)) return MODIFIED
            return SECURE
        }
    }
}
