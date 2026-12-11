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

/** First-in, first-out queue of delayed player-kind messages (spec ui/chat statements 11 to 15). */
class ChatDelayQueue(private val clock: () -> Long = { System.nanoTime() / 1_000_000L }) {
    private val entries = ArrayDeque<Entry>()
    var released = 0L
        private set

    val size: Int @Synchronized get() = entries.size

    /** Queues [release], or releases it at once when [delay] is 0; [release] returns whether the message was shown. */
    @Synchronized
    fun add(delay: Long, signature: ByteArray?, release: () -> Boolean) {
        if (delay <= 0L) return release(release)
        entries += Entry(signature, release)
    }

    private fun release(release: () -> Boolean) {
        if (release()) released = clock()
    }

    @Synchronized
    fun tick(delay: Long, paused: Boolean) {
        if (paused) {
            if (delay > 0L) released += PAUSED_CREDIT
            return
        }
        if (delay <= 0L) {
            if (entries.isNotEmpty()) flush()
            return
        }
        if (clock() < released + delay) return
        while (entries.isNotEmpty()) {
            val entry = entries.removeFirst()
            if (entry.release()) {
                released = clock()
                return
            }
        }
    }

    @Synchronized
    fun flush() {
        while (entries.isNotEmpty()) release(entries.removeFirst().release)
        released = 0L
    }

    /** Releases exactly the head entry, shown or not (the queue indicator click). */
    @Synchronized
    fun expand() {
        release(entries.removeFirstOrNull()?.release ?: return)
    }

    /** Removes every entry with [signature]; false when there was none. */
    @Synchronized
    fun remove(signature: ByteArray): Boolean = entries.removeAll { it.signature?.contentEquals(signature) == true }

    private class Entry(val signature: ByteArray?, val release: () -> Boolean)

    companion object {
        const val PAUSED_CREDIT = 50L
        const val MAX_SECONDS = 6.0

        fun millis(seconds: Double) = (seconds * 1000.0).toLong()

        /** The option label key and its argument with one decimal, null for 0. */
        fun label(seconds: Double): Pair<String, String?> = if (seconds <= 0.0) Pair("options.chat.delay_none", null) else Pair("options.chat.delay", "%.1f".format(java.util.Locale.ROOT, seconds))
    }
}
