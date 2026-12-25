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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The events are those of GLFW 3.5 with fcitx5 over XIM. */
class ComposingKeysTest {
    private var now = 0L
    private var server = 0L
    private val passed = ArrayList<Pair<KeyCodes, KeyChangeTypes>>()
    private val keys = ComposingKeys({ now }, { server }) { code, change -> passed += code to change }

    private fun letter(code: KeyCodes) = assertFalse(keys.key(code, KeyChangeTypes.PRESS, types = true))

    private fun poll(count: Int, millis: Long = ComposingKeys.ANSWER_TIME) = repeat(count) {
        now += millis
        keys.polled()
    }

    /** A letter the input method keeps: it had the time to answer. */
    private fun taken(code: KeyCodes) {
        letter(code)
        poll(3)
    }

    private fun press(code: KeyCodes) = keys.key(code, KeyChangeTypes.PRESS)
    private fun repeat(code: KeyCodes) = keys.key(code, KeyChangeTypes.REPEAT)
    private fun release(code: KeyCodes) = keys.key(code, KeyChangeTypes.RELEASE)

    private fun typed(code: KeyCodes) {
        taken(code)
        keys.clear()
    }

    @Test
    fun `the enter that accepts a word is not for the chat, the next one is`() {
        taken(KeyCodes.KEY_N)
        taken(KeyCodes.KEY_I)
        assertTrue(press(KeyCodes.KEY_ENTER))
        keys.clear() // the word arrives
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `backspace deletes the composed letters first`() {
        taken(KeyCodes.KEY_N)
        taken(KeyCodes.KEY_I)
        assertEquals(listOf(true, true, false), List(3) { press(KeyCodes.KEY_BACKSPACE) })
    }

    @Test
    fun `escape ends the composition before it closes the screen`() {
        taken(KeyCodes.KEY_N)
        assertTrue(press(KeyCodes.KEY_ESCAPE))
        assertFalse(press(KeyCodes.KEY_ESCAPE))
    }

    @Test
    fun `arrows choose a candidate`() {
        taken(KeyCodes.KEY_N)
        assertTrue(press(KeyCodes.KEY_DOWN))
        assertTrue(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `keys that brought their character leave all others alone`() {
        typed(KeyCodes.KEY_N)
        for (code in listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_BACKSPACE, KeyCodes.KEY_ESCAPE, KeyCodes.KEY_LEFT)) assertFalse(press(code))
    }

    @Test
    fun `keys that edit no text always come through`() {
        taken(KeyCodes.KEY_N)
        assertFalse(press(KeyCodes.KEY_F2))
    }

    private fun text(text: String) = text.codePoints().forEach(keys::char)

    @Test
    fun `korean without callbacks - the letters after an accepted syllable are still composed`() {
        for (code in listOf(KeyCodes.KEY_G, KeyCodes.KEY_K, KeyCodes.KEY_S, KeyCodes.KEY_R)) taken(code)
        text("한") // the last letter begins the next syllable
        assertEquals(listOf(true, false), List(2) { press(KeyCodes.KEY_BACKSPACE) })

        for (code in listOf(KeyCodes.KEY_G, KeyCodes.KEY_K, KeyCodes.KEY_S, KeyCodes.KEY_K)) taken(code)
        text("하") // the third letter moved to the next syllable
        assertEquals(listOf(true, true, false), List(3) { press(KeyCodes.KEY_BACKSPACE) })

        taken(KeyCodes.KEY_G)
        taken(KeyCodes.KEY_K)
        assertTrue(press(KeyCodes.KEY_ENTER))
        text("하")
        assertFalse(press(KeyCodes.KEY_ENTER))

        taken(KeyCodes.KEY_G)
        taken(KeyCodes.KEY_K)
        taken(KeyCodes.KEY_SPACE)
        text("하 ")
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `strokes of korean characters`() {
        for ((text, strokes) in listOf("가" to 2, "한" to 3, "의" to 3, "값" to 4, "꿹" to 5, "있" to 3, "ㅋ" to 1, "ㄳ" to 2, "ㅏ" to 1, "ㅢ" to 2)) {
            assertEquals(strokes, Hangul.strokes(text.codePointAt(0)), text)
        }
        for (other in "aあ你 ") assertFalse(Hangul.contains(other.code))
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `without a display no input method has callbacks`() {
        assertFalse(X11InputMethod.hasCallbacks("none:0"))
    }

    /** The input method answers with the next poll. */
    private fun answered(code: KeyCodes, composing: Boolean, text: Boolean = false) {
        letter(code)
        keys.polled()
        if (text) keys.clear()
        keys.preedit(composing)
        poll(3)
    }

    @Test
    fun `korean - a syllable accepted by the next one leaves that composing`() {
        for (code in listOf(KeyCodes.KEY_G, KeyCodes.KEY_K, KeyCodes.KEY_S)) answered(code, true)
        answered(KeyCodes.KEY_R, true, text = true)
        assertTrue(press(KeyCodes.KEY_BACKSPACE))
        keys.preedit(false)
        assertFalse(press(KeyCodes.KEY_BACKSPACE)) // the finished syllable

        answered(KeyCodes.KEY_G, true)
        answered(KeyCodes.KEY_R, true, text = true)
        assertTrue(press(KeyCodes.KEY_ENTER)) // only accepts the last syllable
        keys.clear()
        keys.preedit(false)
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `korean - the accepted syllable may come after the empty composition`() { // ibus
        answered(KeyCodes.KEY_G, true)
        taken(KeyCodes.KEY_R)
        keys.preedit(false)
        keys.clear()
        keys.preedit(true)
        assertTrue(press(KeyCodes.KEY_BACKSPACE))
    }

    @Test
    fun `japanese - two letters are one character, which one backspace deletes`() {
        answered(KeyCodes.KEY_K, true)
        answered(KeyCodes.KEY_A, true)
        assertTrue(press(KeyCodes.KEY_BACKSPACE))
        keys.preedit(false)
        assertFalse(press(KeyCodes.KEY_BACKSPACE))
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `a key right after a letter waits for the answer, but not for one that never comes`() {
        answered(KeyCodes.KEY_K, false)
        letter(KeyCodes.KEY_A)
        assertTrue(press(KeyCodes.KEY_ENTER)) // within the same poll
        poll(3)
        assertEquals(listOf(KeyCodes.KEY_ENTER to KeyChangeTypes.PRESS), passed)
        assertFalse(press(KeyCodes.KEY_ENTER)) // such as the key that switches the input method
    }

    @Test
    fun `a composition ends with the focus`() {
        answered(KeyCodes.KEY_K, true)
        assertTrue(keys.focusLost())
        assertFalse(keys.focusLost())
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `keys come through again when the input method is gone`() {
        answered(KeyCodes.KEY_K, true)
        repeat(3) { assertTrue(press(KeyCodes.KEY_BACKSPACE)) } // held down, the answers are on their way
        keys.preedit(true)
        assertTrue(press(KeyCodes.KEY_ENTER))
        poll(3)
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `a held key that ended a composition does nothing else until its release`() {
        for (callbacks in listOf(false, true)) {
            for (code in listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER, KeyCodes.KEY_ESCAPE)) {
                if (callbacks) answered(KeyCodes.KEY_N, true) else taken(KeyCodes.KEY_N)
                assertTrue(press(code))
                if (callbacks) keys.preedit(false) else keys.char('n'.code)
                repeat(3) {
                    poll(3)
                    assertTrue(repeat(code), "$code $callbacks")
                }
                assertTrue(keys.outside(code, KeyChangeTypes.REPEAT)) // the text field may be gone
                assertFalse(release(code))
                assertFalse(press(code))
                assertFalse(repeat(code))
                release(code)
            }
        }
        assertEquals(emptyList<Any>(), passed)
    }

    @Test
    fun `a held key counts as pressed again after the focus was away`() {
        answered(KeyCodes.KEY_N, true)
        assertTrue(press(KeyCodes.KEY_ESCAPE))
        keys.focusLost()
        assertFalse(repeat(KeyCodes.KEY_ESCAPE))
    }

    @Test
    fun `a held backspace goes on with the finished text`() {
        answered(KeyCodes.KEY_N, true)
        assertTrue(press(KeyCodes.KEY_BACKSPACE))
        keys.preedit(false)
        assertFalse(repeat(KeyCodes.KEY_BACKSPACE))
    }

    @Test
    fun `at a high frame rate an answer still has its time`() {
        answered(KeyCodes.KEY_K, true)
        assertTrue(press(KeyCodes.KEY_BACKSPACE))
        poll(20, 2L)
        assertTrue(press(KeyCodes.KEY_ENTER))

        keys.preedit(false)
        letter(KeyCodes.KEY_A)
        poll(20, 2L)
        assertTrue(press(KeyCodes.KEY_ENTER))
        assertEquals(emptyList<Any>(), passed)
    }

    @Test
    fun `at a low frame rate time alone is no answer`() {
        answered(KeyCodes.KEY_K, true)
        assertTrue(press(KeyCodes.KEY_BACKSPACE))
        poll(1, 1000L)
        assertTrue(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `an enter right after letters waits for them, with all that follows`() {
        val enter = listOf(KeyChangeTypes.PRESS, KeyChangeTypes.RELEASE).map { KeyCodes.KEY_ENTER to it }
        for (callbacks in listOf(false, true)) {
            if (callbacks) keys.preedit(false)
            passed.clear()
            letter(KeyCodes.KEY_H)
            letter(KeyCodes.KEY_I)
            assertTrue(press(KeyCodes.KEY_ENTER))
            assertTrue(release(KeyCodes.KEY_ENTER))
            keys.char('h'.code)
            keys.polled()
            assertEquals(emptyList<Any>(), passed)
            keys.char('i'.code)
            assertEquals(emptyList<Any>(), passed) // before the event of the character
            keys.polled()
            assertEquals(enter, passed)
            assertFalse(press(KeyCodes.KEY_ENTER))
        }
    }

    @Test
    fun `an enter waits for all letters, however slowly they come`() {
        for (letter in "hallo") letter(KeyCodes.KEY_H)
        press(KeyCodes.KEY_ENTER)
        for (letter in "hallo") { // a character every other frame, at 10 frames per second
            poll(2)
            assertEquals(emptyList<Any>(), passed)
            keys.char(letter.code)
        }
        keys.polled()
        assertEquals(listOf(KeyCodes.KEY_ENTER to KeyChangeTypes.PRESS), passed)
    }

    @Test
    fun `an enter before a letter comes before its character`() {
        letter(KeyCodes.KEY_H)
        press(KeyCodes.KEY_ENTER)
        assertTrue(keys.key(KeyCodes.KEY_T, KeyChangeTypes.PRESS, types = true))
        keys.char('h'.code)
        assertEquals(emptyList<Any>(), passed)
        keys.char('t'.code)
        assertEquals(listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_T).map { it to KeyChangeTypes.PRESS }, passed)
    }

    @Test
    fun `an enter that waited is the input method's when it composes`() {
        letter(KeyCodes.KEY_N) // tells its composition
        press(KeyCodes.KEY_ENTER)
        keys.preedit(true)
        keys.preedit(false)
        keys.char('に'.code)
        poll(3)
        assertTrue(repeat(KeyCodes.KEY_ENTER))
        release(KeyCodes.KEY_ENTER)
        assertEquals(emptyList<Any>(), passed)
    }

    @Test
    fun `without callbacks an enter that waited is the input method's when no letter came or a composed one`() {
        letter(KeyCodes.KEY_N)
        press(KeyCodes.KEY_ENTER)
        release(KeyCodes.KEY_ENTER)
        poll(3)
        assertEquals(listOf(KeyCodes.KEY_ENTER to KeyChangeTypes.RELEASE), passed)
        assertFalse(press(KeyCodes.KEY_ENTER))
        release(KeyCodes.KEY_ENTER)

        letter(KeyCodes.KEY_G)
        letter(KeyCodes.KEY_K)
        press(KeyCodes.KEY_ENTER)
        text("하")
        assertTrue(repeat(KeyCodes.KEY_ENTER))
        assertEquals(1, passed.size)
    }

    @Test
    fun `keys that waited are not lost with the focus, nor a release with the text field`() {
        letter(KeyCodes.KEY_N)
        press(KeyCodes.KEY_ENTER)
        keys.focusLost()
        assertEquals(listOf(KeyCodes.KEY_ENTER to KeyChangeTypes.PRESS), passed)
        passed.clear()

        letter(KeyCodes.KEY_N)
        press(KeyCodes.KEY_ENTER)
        release(KeyCodes.KEY_W)
        keys.clear()
        assertEquals(listOf(KeyCodes.KEY_W to KeyChangeTypes.RELEASE), passed)
    }

    @Test
    fun `an aborted compose sequence costs no enter`() {
        fun compose(code: KeyCodes, types: Boolean) = assertFalse(keys.key(code, KeyChangeTypes.PRESS, types, startsSequence = { true }))
        compose(KeyCodes.KEY_RIGHT_ALT, false)
        taken(KeyCodes.KEY_A)
        taken(KeyCodes.KEY_Q)
        assertFalse(press(KeyCodes.KEY_ENTER))

        compose(KeyCodes.KEY_APOSTROPHE, true) // a dead key
        taken(KeyCodes.KEY_E)
        text("é")
        assertFalse(press(KeyCodes.KEY_ENTER))
        taken(KeyCodes.KEY_N) // composed again
        assertTrue(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `dead keys and compose start a sequence`() {
        for (symbol in listOf(0xFF20L, 0xFE51L, 0xFE57L)) assertTrue(X11InputMethod.startsSequence(symbol))
        for (symbol in listOf('a'.code.toLong(), 0xFE03L, 0xFF0DL)) assertFalse(X11InputMethod.startsSequence(symbol))
        assertEquals(0x2001, X11InputMethod.lookupState(1, 1))
        assertEquals(0x6080, X11InputMethod.lookupState(3, -128))
    }

    @Test
    fun `a space begins no composition`() { // it switches some input methods
        taken(KeyCodes.KEY_SPACE)
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `an input method that closes its candidates without a report still composes`() {
        server = 5L
        answered(KeyCodes.KEY_G, true)
        assertTrue(press(KeyCodes.KEY_ESCAPE)) // the list
        release(KeyCodes.KEY_ESCAPE)
        poll(3)
        assertTrue(press(KeyCodes.KEY_ENTER)) // the syllable
        release(KeyCodes.KEY_ENTER)
        keys.preedit(false)
        assertFalse(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `an input method that never answers again keeps no key`() {
        server = 5L
        answered(KeyCodes.KEY_G, true)
        assertEquals(listOf(true, true, false), List(3) { press(KeyCodes.KEY_ENTER).also { release(KeyCodes.KEY_ENTER); poll(3) } })
        for (next in listOf(0L, 6L)) { // ended, or started again
            server = 5L
            answered(KeyCodes.KEY_G, true)
            assertTrue(press(KeyCodes.KEY_ENTER))
            release(KeyCodes.KEY_ENTER)
            poll(3)
            server = next
            assertFalse(press(KeyCodes.KEY_ENTER))
        }
    }

    @Test
    fun `shortcuts are never the input method's`() {
        assertFalse(shortcut(KeyCodes.KEY_BACKSPACE))
        taken(KeyCodes.KEY_N)
        assertFalse(shortcut(KeyCodes.KEY_LEFT_CONTROL))
        shortcut(KeyCodes.KEY_BACKSPACE)
        poll(3)
        assertEquals(listOf(KeyCodes.KEY_BACKSPACE to KeyChangeTypes.PRESS), passed)
        assertTrue(press(KeyCodes.KEY_BACKSPACE))
    }

    private fun shortcut(code: KeyCodes) = keys.key(code, KeyChangeTypes.PRESS, types = code == KeyCodes.KEY_V, shortcut = true)

    @Test
    fun `a paste comes after the text composed before it`() {
        val paste = listOf(KeyCodes.KEY_V to KeyChangeTypes.PRESS)
        for (callbacks in listOf(false, true)) {
            if (callbacks) answered(KeyCodes.KEY_N, true) else taken(KeyCodes.KEY_N)
            assertTrue(shortcut(KeyCodes.KEY_V))
            if (callbacks) keys.preedit(false)
            keys.polled()
            text("にほ")
            assertEquals(emptyList<Any>(), passed) // before the event of the last character
            keys.polled()
            assertEquals(paste, passed)
            passed.clear()
        }
        answered(KeyCodes.KEY_N, true)
        shortcut(KeyCodes.KEY_V)
        keys.preedit(true) // goes on
        assertEquals(emptyList<Any>(), passed)
        poll(3)
        assertEquals(paste, passed)
        assertTrue(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `the key that opens the text field begins no composition there`() {
        assertFalse(keys.outside(KeyCodes.KEY_T, KeyChangeTypes.PRESS, types = true))
        keys.polled()
        assertTrue(keys.preedit(true))

        keys.outside(KeyCodes.KEY_T, KeyChangeTypes.PRESS, types = true)
        letter(KeyCodes.KEY_G)
        assertFalse(keys.preedit(true))

        keys.outside(KeyCodes.KEY_T, KeyChangeTypes.PRESS, types = true)
        poll(3)
        assertFalse(keys.preedit(true)) // not from a key
    }

    @Test
    fun `a text field that closes does not end the composition`() {
        answered(KeyCodes.KEY_K, true)
        keys.clear()
        assertTrue(press(KeyCodes.KEY_ENTER))
    }

    @Test
    fun `only a named input method counts`() {
        fun inputMethod(value: String?) = ComposingKeys.inputMethod(if (value == null) emptyMap() else mapOf("XMODIFIERS" to value))
        assertTrue(inputMethod("@im=fcitx"))
        assertTrue(inputMethod("@im=ibus"))
        for (value in listOf(null, "", "@im=", "@im=none")) assertFalse(inputMethod(value))
    }
}
