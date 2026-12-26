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

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.config.KeptFiles
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readLines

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
        /** The file could neither be read nor kept. */
        private var blocked = false

        /** The entries are those of the file, as far as this client knows. */
        private var saved = true
        val entries: MutableList<String> = (load() ?: emptyList()).toMutableList()

        /** Commands may hold passwords. */
        private val private get() = file != null && !KeptFiles.inShared(file)

        private fun load(): List<String>? {
            val source = KeptFiles.readable(file ?: return null, private)
            if (!source.exists()) return null
            if (private) KeptFiles.restrict(source)
            return try {
                val lines = source.readLines(Charsets.UTF_8)
                blocked = false
                if (lines.none { '\u0000' in it }) return lines
                keep(file, IOException("It has zeros")) // after a power loss
                lines.filter { '\u0000' !in it }
            } catch (error: Throwable) {
                keep(file, error)
                null
            }
        }

        private fun keep(file: Path, error: Throwable) {
            val kept = catchAll { KeptFiles.copy(file, ".corrupt", private) }
            blocked = kept == null
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read all of the command history. ${if (kept == null) "It is not saved" else "It was kept as $kept"}: $error" }
        }

        /** The file is read, changed and written without another save between. */
        fun add(text: String) = if (file == null) write(text) else KeptFiles.exclusive(file) { write(text) }

        private fun write(text: String) {
            if (saved || blocked) load()?.takeIf { it != entries }?.let { entries.clear(); entries += it } // of another client
            if (!entries.addBounded(text, MAX_COMMANDS)) return
            if (file == null || blocked) return
            try {
                file.parent?.let { Files.createDirectories(it) }
                KeptFiles.replace(file, entries.joinToString("") { it + System.lineSeparator() }.toByteArray(Charsets.UTF_8), private = private)
                saved = true
            } catch (error: Throwable) {
                saved = false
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
