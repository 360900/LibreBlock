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

import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Routes chat speech by narrator mode (spec ui/chat statements 42 and 43). */
class ChatNarrator(
    private val mode: () -> NarratorModes,
    private val volume: () -> Float,
    var speaker: Speaker = Speaker { text, interrupt, volume -> Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Narrator (interrupt=$interrupt, volume=$volume): $text" } },
) {

    /** Queued, not interrupting speech; skipped when [text] is empty. */
    fun narrate(kind: Kind, text: String) {
        if (text.isEmpty() || !kind.speaks(mode())) return
        speaker.speak(text, false, volume())
    }

    /** Immediate system speech: clears pending speech and interrupts. */
    fun narrateNow(text: String) {
        if (text.isEmpty() || !Kind.SYSTEM.speaks(mode())) return
        speaker.speak(text, true, volume())
    }

    enum class Kind {
        CHAT,
        SYSTEM_OR_CHAT,
        SYSTEM,
        ;

        fun speaks(mode: NarratorModes) = when (this) {
            CHAT -> mode.chat
            SYSTEM_OR_CHAT -> mode != NarratorModes.OFF
            SYSTEM -> mode.system
        }
    }

    fun interface Speaker {
        fun speak(text: String, interrupt: Boolean, volume: Float)
    }
}
