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

import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import java.time.Duration
import java.time.Instant

/** Trust of a player chat message on release (spec ui/chat statement 4b, protocol/secure-chat statement 31); [name] lowercased is the chat log name. */
enum class ChatTrust {
    SECURE,
    MODIFIED,
    NOT_SECURE,
    ;

    companion object {
        val EXPIRY: Duration = Duration.ofMinutes(7)
        const val SEGMENTS = 65536
        const val LENGTH = 1048576

        fun segments(text: ChatComponent): Sequence<ChatComponent> = when (text) {
            is BaseComponent -> text.parts.asSequence().flatMap { segments(it) }
            else -> sequenceOf(text)
        }

        /** The raw string of the first [SEGMENTS] segments, cut at [LENGTH] code units. */
        fun plain(text: ChatComponent): String {
            val builder = StringBuilder()
            for (segment in segments(text).take(SEGMENTS)) {
                val raw = (segment as? TextComponent)?.raw ?: segment.message
                builder.append(raw, 0, minOf(raw.length, LENGTH - builder.length))
                if (builder.length >= LENGTH) break
            }
            return builder.toString()
        }

        private fun customFont(text: ChatComponent): Boolean {
            var count = 0
            for (segment in segments(text)) {
                if (++count > SEGMENTS || ChatText.usesCustomFont(segment)) return true
            }
            return false
        }

        fun evaluate(integratedOwn: Boolean, signed: Boolean, arrival: Instant, timestamp: Instant, decorated: ChatComponent, text: String, unsigned: ChatComponent?): ChatTrust {
            if (integratedOwn) return SECURE
            if (!signed || arrival.isAfter(timestamp.plus(EXPIRY))) return NOT_SECURE
            if (text !in plain(decorated)) return MODIFIED
            if (unsigned != null && customFont(unsigned)) return MODIFIED
            return SECURE
        }
    }
}
