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

package org.libreblock.gui.rendering.system.opengl

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import java.util.ArrayDeque
import java.util.Locale

/** The 10 most recent OpenGL debug messages for crash reports (spec other/gaps-9 statement 6.3, `GL debug messages`). */
class GlDebugMessages(private val capacity: Int = MAX_POLL, private val log: Log = Log { false }) {
    /** Where the messages wait until [poll] takes them; a callback instead would attach driver threads to the JVM, which then never finishes exiting. */
    fun interface Log {
        /** Gives the oldest message to [add]; false when there is none. */
        fun next(add: (source: Int, type: Int, id: Int, severity: Int, text: String) -> Unit): Boolean
    }

    private class Message(val id: Int, val source: Int, val type: Int, val severity: Int, val text: String) {
        var count = 1

        fun same(id: Int, source: Int, type: Int, severity: Int, text: String) = this.id == id && this.source == source && this.type == type && this.severity == severity && this.text == text

        override fun toString() = "id=$id, source=${source(source)}, type=${type(type)}, severity=${severity(severity)}, message='$text' x $count"
    }

    private val thread = Thread.currentThread()
    private val messages = ArrayDeque<Message>()
    private var polled = false
    private var full = false
    private var last = 0L

    /** Takes what the driver has kept and returns how many; only on the thread of the context. */
    fun poll(): Int {
        if (Thread.currentThread() !== thread) return 0
        for (index in 0 until MAX_POLL) if (!log.next(::add)) return index
        return MAX_POLL
    }

    /** Polls after a frame. A threaded driver works off its whole queue to answer, so it is asked once per [INTERVAL], and again in the next frame only if its log of [capacity] messages was full. */
    fun frame(nanos: Long) {
        if (polled && !full && nanos - last < INTERVAL) return
        polled = true
        last = nanos
        full = poll() >= capacity
    }

    @Synchronized
    fun add(source: Int, type: Int, id: Int, severity: Int, text: String) {
        val last = messages.peekLast()
        if (last != null && last.same(id, source, type, severity, text)) {
            last.count++
            return
        }
        messages.addLast(Message(id, source, type, severity, text))
        if (messages.size > LIMIT) messages.removeFirst()
    }

    fun text(): String {
        catchAll { poll() }
        return synchronized(this) { messages.joinToString("\n") }
    }

    companion object {
        const val LIMIT = 10
        private const val MAX_POLL = 1000
        const val INTERVAL = 1_000_000_000L
        @Volatile var active: GlDebugMessages? = null

        /** Whether to ask the driver for debug messages: only with a nonzero verbosity setting, and only when the driver supports it. */
        fun enabled(verbosity: Int, extension: Boolean) = verbosity > 0 && extension

        private fun unknown(value: Int) = "Unknown (0x${String.format(Locale.ROOT, "%08X", value)})"

        fun source(value: Int) = when (value) {
            0x8246 -> "API"
            0x8247 -> "WINDOW SYSTEM"
            0x8248 -> "SHADER COMPILER"
            0x8249 -> "THIRD PARTY"
            0x824A -> "APPLICATION"
            0x824B -> "OTHER"
            else -> unknown(value)
        }

        fun type(value: Int) = when (value) {
            0x824C -> "ERROR"
            0x824D -> "DEPRECATED BEHAVIOR"
            0x824E -> "UNDEFINED BEHAVIOR"
            0x824F -> "PORTABILITY"
            0x8250 -> "PERFORMANCE"
            0x8251 -> "OTHER"
            0x8268 -> "MARKER"
            else -> unknown(value)
        }

        fun severity(value: Int) = when (value) {
            0x9146 -> "HIGH"
            0x9147 -> "MEDIUM"
            0x9148 -> "LOW"
            0x826B -> "NOTIFICATION"
            else -> unknown(value)
        }
    }
}
