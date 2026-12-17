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

package org.libreblock.gui.narrator

import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Routes speech to the backend by channel and mode (ui/social-accessibility 2.2 and 2.3). */
class Narrator(
    val backend: NarratorBackend,
    private val getMode: () -> NarratorModes,
    private val setMode: (NarratorModes) -> Unit = {},
    private val volume: () -> Float = { 1.0f },
) {
    /** Called with the toast title key and optional message after a mode change. */
    var toast: (title: String, message: List<String>) -> Unit = { _, _ -> }
    var translator: (String, Array<out Any?>) -> String = { key, _ -> key }

    fun translate(key: String, vararg data: Any?) = translator(key, data)

    val mode get() = getMode()
    val active get() = backend.active && mode != NarratorModes.OFF

    fun say(channel: NarratorChannels, text: String) {
        if (channel.speaks(mode)) speak(text, channel.interrupt, volume())
    }

    /** Speaks [text] already allowed by the mode, clearing the queue first when it interrupts. */
    fun speak(text: String, interrupt: Boolean, volume: Float) {
        if (text.isEmpty()) return
        if (interrupt) backend.clear()
        send(text, interrupt, volume)
    }

    /** Speaks [text] with the interrupt flag, whatever the mode. */
    fun sayDirect(text: String) {
        if (text.isNotEmpty()) send(text, true, volume())
    }

    private fun send(text: String, interrupt: Boolean, volume: Float) {
        Log.log(LogMessageType.GENERAL, LogLevels.VERBOSE) { "Narrator${if (interrupt) " (interrupt)" else ""}: ${text.replace("\n", "\\n")}" }
        backend.say(text, interrupt, volume)
    }

    fun clear() {
        if (mode == NarratorModes.OFF || !backend.active) return
        backend.clear()
    }

    /** Clears pending speech whatever the mode. */
    fun clearPending() = backend.clear()

    /** Ctrl+B: cycles the mode when the hotkey is enabled, the backend is active, the key is pressed or repeated and no text box takes input. */
    fun hotkey(enabled: Boolean, release: Boolean, typing: Boolean): Boolean {
        if (!enabled || !backend.active || release || typing) return false
        change(mode.next())
        return true
    }

    fun change(mode: NarratorModes) {
        setMode(mode)
        clear()
        sayDirect("${translate("options.narrator")} : ${translate(mode.key)}")
        when {
            !backend.active -> toast("narrator.toast.disabled", listOf("options.narrator.notavailable"))
            mode == NarratorModes.OFF -> toast("narrator.toast.disabled", emptyList())
            else -> toast("narrator.toast.enabled", listOf(mode.key))
        }
    }
}
