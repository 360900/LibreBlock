/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.chat

import org.libreblock.data.chat.ChatTrust
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.ChatTag

/** Stored chat messages, display lines, scrolling and deletion (spec ui/hud statements 61 and 62, ui/chat statements 15, 16, 18, 19, 39 and 40). Lists are newest first. */
class ChatLog<M, L>(private val split: (Entry<M>) -> List<L>) {
    val messages = ArrayDeque<Entry<M>>()
    val lines = ArrayDeque<Line<M, L>>()
    private val deletions = ArrayDeque<ByteArray>()
    var visibility = Visibility.FULL
        private set
    var focused = false
    var perPage = 0
    var scroll = 0
        private set
    var newMessages = false
        private set

    val pendingDeletions: Int @Synchronized get() = deletions.size

    @Synchronized
    fun add(message: M, source: Source, tag: ChatTag?, tick: Long, signature: ByteArray? = null, tagText: String? = null, trust: ChatTrust? = null) {
        if (!visibility.accepts(source)) return
        val entry = Entry(message, source, tag, tick, signature, tagText, trust)
        addLines(entry)
        messages.addFirst(entry)
        while (messages.size > MAX) messages.removeLast()
    }

    private fun addLines(entry: Entry<M>) {
        val split = split(entry)
        for ((index, line) in split.withIndex()) {
            if (focused && scroll > 0) {
                newMessages = true
                scroll = minOf(scroll + 1, lines.size - perPage)
                if (scroll <= 0) {
                    scroll = 0
                    newMessages = false
                }
            }
            lines.addFirst(Line(entry, line, index == split.lastIndex))
        }
        while (lines.size > MAX) lines.removeLast()
    }

    /** Re-adds every stored message the filter accepts, oldest first (statement 18). */
    @Synchronized
    fun refresh(resetScroll: Boolean) {
        if (resetScroll) resetScroll()
        lines.clear()
        for (entry in messages.reversed()) {
            if (visibility.accepts(entry.source)) addLines(entry)
        }
    }

    @Synchronized
    fun rebuild(visibility: Visibility = this.visibility) {
        this.visibility = visibility
        refresh(false)
    }

    @Synchronized
    fun scroll(delta: Int, perPage: Int) {
        scroll = HudSpec.chatScroll(scroll, delta, lines.size, perPage)
        if (scroll == 0) newMessages = false
    }

    @Synchronized
    fun resetScroll() {
        scroll = 0
        newMessages = false
    }

    /** Replaces the newest message with [signature] by [marker] once it is at least 60 GUI ticks old, else queues the request (statement 15). */
    @Synchronized
    fun delete(signature: ByteArray, tick: Long, marker: M) {
        if (!tryDelete(signature, tick, marker)) deletions += signature
    }

    private fun tryDelete(signature: ByteArray, tick: Long, marker: M): Boolean {
        val index = messages.indexOfFirst { it.signature?.contentEquals(signature) == true }
        if (index < 0) return true
        val entry = messages[index]
        if (tick - entry.tick < DELETION_WAIT) return false
        messages[index] = Entry(marker, Source.SERVER_SYSTEM, ChatTag.SYSTEM, entry.tick, null, null)
        refresh(false)
        return true
    }

    /** Processes the deletion queue, each unpaused HUD tick. */
    @Synchronized
    fun tick(tick: Long, marker: M) {
        deletions.removeAll { tryDelete(it, tick, marker) }
    }

    @Synchronized
    fun clear() {
        messages.clear()
        lines.clear()
        deletions.clear()
        resetScroll()
    }

    @Synchronized
    fun snapshot() = Snapshot(messages.toList(), deletions.toList())

    @Synchronized
    fun restore(snapshot: Snapshot<M>) {
        messages.clear()
        messages.addAll(snapshot.messages)
        deletions.clear()
        deletions.addAll(snapshot.deletions)
        refresh(true)
    }

    enum class Source {
        CLIENT_SYSTEM,
        SERVER_SYSTEM,
        PLAYER,
        ;
    }

    enum class Visibility {
        FULL,
        SYSTEM,
        HIDDEN,
        ;

        fun accepts(source: Source) = when (source) {
            Source.CLIENT_SYSTEM -> true
            Source.PLAYER -> this == FULL
            Source.SERVER_SYSTEM -> this != HIDDEN
        }
    }

    class Entry<M>(val message: M, val source: Source, val tag: ChatTag?, val tick: Long, val signature: ByteArray? = null, val tagText: String? = null, val trust: ChatTrust? = null)
    data class Line<M, L>(val entry: Entry<M>, val content: L, val last: Boolean)
    class Snapshot<M>(val messages: List<Entry<M>>, val deletions: List<ByteArray>)

    companion object {
        const val MAX = 100
        const val DELETION_WAIT = 60
    }
}
