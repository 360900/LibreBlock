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

package org.libreblock.gui.rendering.system.window.glfw

import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/**
 * GLFW reports every key on X11, also those the input method takes for itself: while it composes, the keys that edit or send the text belong to it.
 *
 * An input method with pre-edit callbacks tells its state. For all others the keys are counted that type something but brought no character. While that is open, right
 * after such a key, all keys wait: [pass] gets them if they are not the input method's. [server] is the X11 window of the running input method, 0 if unknown.
 */
class ComposingKeys(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val server: () -> Long = { 0L },
    private val pass: (KeyCodes, KeyChangeTypes) -> Unit = { _, _ -> },
) {
    private class Key(val code: KeyCodes, val change: KeyChangeTypes, val text: Boolean)

    /** Something the input method was asked: its answer comes with one of the next polls, or it has none. */
    private inner class Question {
        private var polls = -1
        private var askedAt = 0L

        val open get() = polls >= 0
        val overdue get() = polls >= ANSWER_POLLS && clock() - askedAt >= ANSWER_TIME

        fun ask() {
            polls = 0
            askedAt = clock()
        }

        fun close() {
            polls = -1
        }

        fun polled() {
            if (polls in 0 until ANSWER_POLLS) polls++
        }
    }

    private var callbacks = false
    private var composing = false
    private var composer = 0L

    /** A key that should have changed the composition. */
    private val change = Question()
    private var silent = false

    /** The keys without a character, and the first and last of them. */
    private var taken = 0
    private val first = Question()
    private val last = Question()

    /** The keys after a dead key or Compose bring one character or, if they do not fit, none. */
    private var sequence = false

    /** Pressed for the input method and not released since: the repeats are not for the game either. */
    private val held = HashSet<KeyCodes>()

    private val waiting = ArrayList<Key>()
    private val wait = Question()
    private var expected = 0
    private var arrived = 0

    /** The first waiting key is a shortcut: the input method accepts the text composed so far, which has to come before what the shortcut does, such as pasting. */
    private var accepting = false

    /** The last letter came before the text field. */
    private val early = Question()

    /**
     * Whether [code] is the input method's, or has to wait. [types] tells if the key has a character, [shortcut] if a modifier other than shift is held, and
     * [startsSequence] if it is a dead key or Compose.
     */
    fun key(code: KeyCodes, change: KeyChangeTypes, types: Boolean = false, shortcut: Boolean = false, startsSequence: () -> Boolean = { false }): Boolean {
        val pressed = change != KeyChangeTypes.RELEASE
        if (pressed) early.close()
        if (change != KeyChangeTypes.REPEAT) held -= code else if (code in held) return true
        if (waiting.isNotEmpty()) {
            waiting += Key(code, change, !shortcut)
            if (types && !shortcut && pressed) count()
            return true
        }
        if (!pressed) return false
        if (shortcut) {
            if ((!composing && taken == 0) || ModifierKeys.of(code) != null) return false
            wait(Key(code, change, false), accepting = true)
            return true
        }
        if (code !in CHANGING) silent = false
        if (code !in EDITING) {
            if (!callbacks && startsSequence()) sequence = true else if (types && !sequence && (code != KeyCodes.KEY_SPACE || taken > 0)) count() // a space begins no composition
            return false
        }
        sequence = false
        if (taken > 0 && !composing && !(if (callbacks) last else first).overdue) {
            wait(Key(code, change, true), accepting = false)
            return true
        }
        if (callbacks) taken = 0
        return take(code)
    }

    private fun wait(key: Key, accepting: Boolean) {
        this.accepting = accepting
        expected = taken
        arrived = 0
        wait.ask()
        waiting += key
    }

    /** A key while no text field takes the text; [types] as for [key]. Returns whether it is the input method's. */
    fun outside(code: KeyCodes, change: KeyChangeTypes, types: Boolean = false): Boolean {
        clear()
        if (change == KeyChangeTypes.REPEAT && code in held) return true
        if (change != KeyChangeTypes.REPEAT) held -= code
        if (types && change != KeyChangeTypes.RELEASE) early.ask()
        return false
    }

    private fun count() {
        if (taken++ == 0) first.ask()
        last.ask()
    }

    /** Whether a composition gets the key [code]. */
    private fun take(code: KeyCodes): Boolean {
        if (composing && change.overdue) {
            // closing a list of candidates is not reported, but two such keys in a row without an answer are no accident
            if (silent || ended()) composing = false else silent = true
            change.close()
        }
        if (composing) {
            if (code in CHANGING && !change.open) change.ask()
        } else {
            if (taken == 0) return false
            if (code in ENDING) taken = 0 else if (code == KeyCodes.KEY_BACKSPACE) taken--
        }
        if (code in ENDING) held += code
        return true
    }

    /** Whether the input method that began the composition is gone; one that can not be found counts as that. */
    private fun ended() = server().let { it == 0L || it != composer }

    /** The input method reported its composition; [present] is false for an empty one. Returns whether its letter was that of the key that opened the text field. */
    fun preedit(present: Boolean): Boolean {
        callbacks = true
        if (present && !composing) composer = server()
        composing = present
        answered()
        if (present && !accepting) resolve(composed = true)
        return present && early.open && !early.overdue
    }

    /** The character [code] arrived. That ends the composition only if the input method says so: a korean syllable is accepted by the first letter of the next. */
    fun char(code: Int) {
        if (waiting.isNotEmpty()) {
            if (accepting) arrived++ else if (code >= IDEOGRAPHS) resolve(composed = true) else if (arrived++ >= expected) resolve(composed = false)
            wait.ask() // they come one by one
        }
        val left = when {
            Hangul.contains(code) -> taken - Hangul.strokes(code)
            code < IDEOGRAPHS && !first.overdue -> taken - 1 // those of the next keys are on their way
            else -> 0
        }
        answered()
        taken = maxOf(0, left)
    }

    private fun answered() {
        taken = 0
        sequence = false
        silent = false
        change.close()
    }

    /** No text field takes the text. */
    fun clear() {
        answered()
        val keys = waiting.toList()
        waiting.clear()
        accepting = false
        for (key in keys) if (key.change == KeyChangeTypes.RELEASE) pass(key.code, key.change)
    }

    /** It is known now whom the waiting keys are for. */
    private fun resolve(composed: Boolean) {
        val keys = waiting.toList()
        waiting.clear()
        accepting = false
        for (key in keys) {
            if (key.change != KeyChangeTypes.REPEAT) held -= key.code else if (key.code in held) continue
            if (composed && key.text && key.change != KeyChangeTypes.RELEASE && key.code in EDITING && take(key.code)) continue
            pass(key.code, key.change)
        }
    }

    /** The window lost the focus, which ends a composition without a report. Returns whether there was one. */
    fun focusLost(): Boolean {
        resolve(composed = false)
        answered()
        held.clear()
        return composing.also { composing = false }
    }

    /** After each polling of events. */
    fun polled() {
        for (question in arrayOf(change, first, last, wait, early)) question.polled()
        if (waiting.isEmpty()) return
        if (accepting) {
            if (wait.overdue || (arrived > 0 && !composing)) resolve(composed = composing)
            return
        }
        if (arrived >= expected) return resolve(composed = false)
        if (!wait.overdue) return
        if (callbacks || arrived > 0) {
            taken = 0
            resolve(composed = false)
        } else {
            resolve(composed = true)
        }
    }

    companion object {
        /**
         * How long to wait for an answer, both of it: at a high frame rate the polls are over before the input method has seen the key, at a low one a poll takes longer.
         * The first poll is the one with the question.
         */
        private const val ANSWER_POLLS = 3
        const val ANSWER_TIME = 100L

        /** From here on no keyboard has a key for a character: it was composed. */
        private const val IDEOGRAPHS = 0x2E80

        private val ENDING = setOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER, KeyCodes.KEY_ESCAPE)

        /** Keys that change a composition. */
        private val CHANGING = ENDING + KeyCodes.KEY_BACKSPACE
        private val EDITING = CHANGING + setOf(
            KeyCodes.KEY_DELETE, KeyCodes.KEY_TAB,
            KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT, KeyCodes.KEY_UP, KeyCodes.KEY_DOWN, KeyCodes.KEY_HOME, KeyCodes.KEY_END, KeyCodes.KEY_PAGE_UP, KeyCodes.KEY_PAGE_DOWN,
        )

        /** The input method for X11 programs that [environment] names. */
        fun inputMethodName(environment: Map<String, String>): String? {
            val name = environment["XMODIFIERS"]?.substringAfter("@im=", "")?.substringBefore('@')
            return if (name.isNullOrEmpty() || name == "none") null else name
        }

        fun inputMethod(environment: Map<String, String>) = inputMethodName(environment) != null
    }
}
