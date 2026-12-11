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

import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.ChatTag

/** Stored chat messages, display lines and scrolling (spec ui/hud statements 61 and 62). Lists are newest first. */
class ChatLog<M, L>(private val split: (Entry<M>) -> List<L>) {
    val messages = ArrayDeque<Entry<M>>()
    val lines = ArrayDeque<Line<M, L>>()
    var visibility = Visibility.FULL
        private set
    var focused = false
    var scroll = 0
        private set
    var newMessages = false
        private set

    @Synchronized
    fun add(message: M, source: Source, tag: ChatTag?, tick: Long) {
        if (!visibility.accepts(source)) return
        val entry = Entry(message, source, tag, tick)
        messages.addFirst(entry)
        while (messages.size > MAX) messages.removeLast()
        addLines(entry, true)
    }

    private fun addLines(entry: Entry<M>, scroll: Boolean) {
        val split = split(entry)
        for ((index, line) in split.withIndex()) {
            if (scroll && focused && this.scroll > 0) {
                newMessages = true
                this.scroll++
            }
            lines.addFirst(Line(entry, line, index == split.lastIndex))
        }
        while (lines.size > MAX) lines.removeLast()
    }

    @Synchronized
    fun clear() {
        messages.clear()
        lines.clear()
        scroll = 0
        newMessages = false
    }

    @Synchronized
    fun rebuild(visibility: Visibility = this.visibility) {
        this.visibility = visibility
        lines.clear()
        scroll = 0
        newMessages = false
        for (entry in messages.reversed()) {
            if (visibility.accepts(entry.source)) addLines(entry, false)
        }
    }

    @Synchronized
    fun scroll(delta: Int, perPage: Int) {
        scroll = HudSpec.chatScroll(scroll, delta, lines.size, perPage)
        if (scroll == 0) newMessages = false
    }

    fun resetScroll() = scroll(-scroll, 0)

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

    data class Entry<M>(val message: M, val source: Source, val tag: ChatTag?, val tick: Long)
    data class Line<M, L>(val entry: Entry<M>, val content: L, val last: Boolean)

    companion object {
        const val MAX = 100
    }
}
