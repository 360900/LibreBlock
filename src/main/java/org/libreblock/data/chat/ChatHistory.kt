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

import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.writeLines

/** Sent chat history and the persistent command history (spec ui/chat statement 27). */
class ChatHistory(val commands: Commands) {
    val entries: MutableList<String> = commands.entries.toMutableList()
    var position = entries.size
        private set
    private var saved = ""

    fun add(text: String) {
        entries.addBounded(text, MAX)
        if (text.startsWith('/')) commands.add(text)
    }

    /** Sets the session history to the persistent command list (statement 39). */
    fun reset() {
        entries.clear()
        entries += commands.entries
    }

    /** Puts the position at the end, done each time the chat screen is laid out. */
    fun layout() {
        position = entries.size
    }

    /** Moves by [delta]; returns the new input, or null when the position did not change. */
    fun move(delta: Int, input: String): String? {
        val next = (position + delta).coerceIn(0, entries.size)
        if (next == position) return null
        if (next == entries.size) {
            position = next
            return saved
        }
        if (position == entries.size) saved = input
        position = next
        return entries[next]
    }

    class Commands(private val file: Path?) {
        val entries: MutableList<String> = load()

        private fun load(): MutableList<String> {
            if (file == null || !file.exists()) return mutableListOf()
            return try {
                file.readLines(Charsets.UTF_8).toMutableList()
            } catch (error: Throwable) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read command history: $error" }
                mutableListOf()
            }
        }

        fun add(text: String) {
            if (!entries.addBounded(text, MAX_COMMANDS)) return
            file ?: return
            try {
                file.parent?.let { Files.createDirectories(it) }
                file.writeLines(entries, Charsets.UTF_8)
            } catch (error: Throwable) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not save command history: $error" }
            }
        }

        companion object {
            val DEFAULT by lazy { Commands(RunConfiguration.home / "command_history.txt") }
        }
    }

    companion object {
        const val MAX = 100
        const val MAX_COMMANDS = 50

        /** The draft kept when the chat screen closes (statement 28); [restored] is true while the input is an unedited restored draft. */
        fun draft(draft: String?, input: String, submitted: Boolean, escape: Boolean, saveDrafts: Boolean, restored: Boolean): String? = when {
            submitted || escape && !saveDrafts || input.isBlank() -> null
            restored -> draft
            else -> input
        }

        private fun MutableList<String>.addBounded(text: String, max: Int): Boolean {
            if (lastOrNull() == text) return false
            if (size >= max) removeAt(0)
            add(text)
            return true
        }
    }
}
