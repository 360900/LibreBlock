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

import java.util.*

enum class NarrationTriggers { SYSTEM, KEYBOARD, MOUSE }

enum class NarrationPriorities {
    NONE,
    HOVERED,
    FOCUSED,
    ;

    val terminal get() = this == FOCUSED

    companion object {
        fun of(focused: Boolean, hovered: Boolean, trigger: NarrationTriggers) = when {
            trigger == NarrationTriggers.MOUSE && !hovered -> NONE
            focused -> FOCUSED
            hovered -> HOVERED
            else -> NONE
        }
    }
}

/** Delayed screen narration timing (ui/social-accessibility 2.4). */
class NarrationSchedule {
    var next = Long.MAX_VALUE
        private set
    var trigger = NarrationTriggers.SYSTEM
        private set
    var suppressUntil = Long.MIN_VALUE
        private set

    /** After the immediate narration of a screen initialization. */
    fun init(now: Long, keyboard: Boolean) {
        suppressUntil = if (keyboard) Long.MAX_VALUE else now + INIT_SUPPRESS
    }

    private fun schedule(now: Long, delay: Long, trigger: NarrationTriggers, clear: Boolean) {
        next = now + delay
        this.trigger = trigger
        if (clear) suppressUntil = Long.MIN_VALUE
    }

    fun request(now: Long) = schedule(now, 0, NarrationTriggers.SYSTEM, true)
    fun keyboard(now: Long) = schedule(now, ACTION_DELAY, NarrationTriggers.KEYBOARD, true)
    fun mouseAction(now: Long) = schedule(now, ACTION_DELAY, NarrationTriggers.MOUSE, true)
    fun mouseMove(now: Long) = schedule(now, MOVE_DELAY, NarrationTriggers.MOUSE, false)
    fun enabled(now: Long, trigger: NarrationTriggers) = schedule(now, ENABLED_DELAY, trigger, false)

    /** The trigger to narrate with this frame, or null. */
    fun poll(now: Long, active: Boolean): NarrationTriggers? {
        if (!active || now <= next || now <= suppressUntil) return null
        next = Long.MAX_VALUE
        return trigger
    }

    companion object {
        const val INIT_SUPPRESS = 2000L
        const val ACTION_DELAY = 200L
        const val MOVE_DELAY = 750L
        const val ENABLED_DELAY = 2000L
    }
}

/** Picks the widget to narrate from the active entries in tab order (ui/social-accessibility 2.5). */
class NarrationSelector<T : Any> {
    var previous: T? = null
        private set

    data class Selected<T>(val entry: T, val index: Int, val priority: NarrationPriorities)

    fun select(entries: List<T>, trigger: NarrationTriggers, priority: (T) -> NarrationPriorities): Selected<T>? {
        val previous = if (trigger == NarrationTriggers.KEYBOARD) null else this.previous
        var fallback: Selected<T>? = null
        var best: Selected<T>? = null
        for ((index, entry) in entries.withIndex()) {
            val value = priority(entry)
            if (value.terminal) {
                if (entry != previous) return Selected(entry, index, value).also { this.previous = entry }
                fallback = Selected(entry, index, value)
            } else if (value > (best?.priority ?: NarrationPriorities.NONE)) {
                best = Selected(entry, index, value)
            }
        }
        return best ?: fallback
    }
}

enum class NarrationElements { TITLE, POSITION, HINT, USAGE }

/** Writes the parts of a pass at one depth; [trigger] is the pass trigger and [tr] translates into plain text (ui/narration 1). */
interface NarrationOutput {
    val trigger: NarrationTriggers
    fun tr(key: String, vararg data: Any?): String
    fun add(type: NarrationElements, vararg text: String)
    fun nest(): NarrationOutput
}

/** Narration fragments by element type and depth, spoken once while unchanged (ui/social-accessibility 2.6); list parts and parts written twice in a pass always count as changed (ui/narration 2, 3). */
class NarrationCollector {
    private class Key(val type: NarrationElements, val depth: Int) : Comparable<Key> {
        override fun compareTo(other: Key) = compareValuesBy(this, other, { it.type }, { it.depth })
        override fun equals(other: Any?) = other is Key && other.type == type && other.depth == depth
        override fun hashCode() = type.hashCode() * 31 + depth
    }

    private class Entry(var generation: Int, var contents: List<String>, var narrated: Boolean)

    private val entries = TreeMap<Key, Entry>()
    private var generation = 0

    private var translator: (String, Array<out Any?>) -> String = { key, _ -> key }
    private var trigger = NarrationTriggers.SYSTEM

    private inner class Output(private val depth: Int) : NarrationOutput {
        override val trigger get() = this@NarrationCollector.trigger
        override fun tr(key: String, vararg data: Any?) = translator(key, data)

        override fun add(type: NarrationElements, vararg text: String) {
            val contents = text.toList()
            val entry = entries[Key(type, depth)]
            if (entry == null) {
                entries[Key(type, depth)] = Entry(generation, contents, false)
                return
            }
            if (entry.contents != contents || entry.generation != generation - 1 || contents.size > 1) entry.narrated = false
            entry.contents = contents
            entry.generation = generation
        }

        override fun nest(): NarrationOutput = Output(depth + 1)
    }

    fun update(trigger: NarrationTriggers = NarrationTriggers.SYSTEM, translator: (String, Array<out Any?>) -> String = this.translator, builder: (NarrationOutput) -> Unit) {
        generation++
        this.trigger = trigger
        this.translator = translator
        builder(Output(0))
    }

    fun collect(force: Boolean): String {
        val parts = mutableListOf<String>()
        for (entry in entries.values) {
            if (entry.generation != generation || (!force && entry.narrated)) continue
            entry.narrated = true
            parts += entry.contents
        }
        return parts.joinToString(". ")
    }
}
