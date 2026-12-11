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

package org.libreblock.config.key

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.config.key.InputKey.Companion.displayName
import org.libreblock.config.key.InputKey.Companion.toCode
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InputKeyTest {
    private fun keyboard(value: Int) = InputKey(InputKey.Types.KEYBOARD, value)
    private fun mouse(value: Int) = InputKey(InputKey.Types.MOUSE, value)

    @Test
    fun `key names of the data table`() {
        assertEquals("key.keyboard.unknown", keyboard(0).name)
        assertEquals("key.keyboard.a", keyboard(4).name)
        assertEquals("key.keyboard.enter", keyboard(40).name)
        assertEquals("key.keyboard.1", keyboard(30).name)
        assertEquals("key.keyboard.0", keyboard(39).name)
        assertEquals("key.keyboard.caps.lock", keyboard(57).name)
        assertEquals("key.keyboard.f11", keyboard(68).name)
        assertEquals("key.keyboard.keypad.enter", keyboard(88).name)
        assertEquals("key.keyboard.keypad.0", keyboard(98).name)
        assertEquals("key.keyboard.keypad.equal", keyboard(103).name)
        assertEquals("key.keyboard.f24", keyboard(115).name)
        assertEquals("key.keyboard.volume.down", keyboard(129).name)
        assertEquals("key.keyboard.lang9", keyboard(152).name)
        assertEquals("key.keyboard.exsel", keyboard(164).name)
        assertEquals("key.keyboard.keypad.f", keyboard(193).name)
        assertEquals("key.keyboard.keypad.hexadecimal", keyboard(221).name)
        assertEquals("key.keyboard.left.shift", keyboard(225).name)
        assertEquals("key.keyboard.right.win", keyboard(231).name)
        assertEquals("key.keyboard.media.select", keyboard(272).name)
        assertEquals("key.keyboard.end.call", keyboard(290).name)
        assertEquals("key.keyboard.130", keyboard(130).name)
        assertEquals("key.mouse.left", mouse(1).name)
        assertEquals("key.mouse.middle", mouse(2).name)
        assertEquals("key.mouse.right", mouse(3).name)
        assertEquals("key.mouse.4", mouse(4).name)
        assertEquals("key.mouse.12", mouse(12).name)
    }

    @Test
    fun `saved key values`() {
        assertEquals(keyboard(300), InputKey.parse("key.keyboard.300"))
        assertEquals("key.keyboard.300", InputKey.parse("key.keyboard.300").name)
        assertEquals(mouse(9), InputKey.parse("key.mouse.9"))
        assertEquals(InputKey.UNKNOWN, InputKey.parse("key.keyboard.abc"))
        assertEquals(keyboard(-5), InputKey.parse("key.keyboard.-5"))
        assertEquals(keyboard(7), InputKey.parse("key.keyboardX7"))
        assertEquals(keyboard(26), InputKey.parse("key.keyboard.w"))
        assertEquals(mouse(1), InputKey.parse("key.mouse.left"))
        assertEquals(InputKey.UNKNOWN, InputKey.parse("something"))
        assertThrows<IndexOutOfBoundsException> { InputKey.parse("key.keyboard") }
        assertThrows<IndexOutOfBoundsException> { InputKey.parse("key.mouse") }
    }

    @Test
    fun `key codes map to physical values`() {
        assertEquals(keyboard(4), InputKey.of(KeyCodes.KEY_A))
        assertEquals(keyboard(40), InputKey.of(KeyCodes.KEY_ENTER))
        assertEquals(keyboard(225), InputKey.of(KeyCodes.KEY_LEFT_SHIFT))
        assertEquals(mouse(1), InputKey.of(KeyCodes.MOUSE_BUTTON_LEFT))
        assertEquals(mouse(2), InputKey.of(KeyCodes.MOUSE_BUTTON_MIDDLE))
        assertEquals(mouse(3), InputKey.of(KeyCodes.MOUSE_BUTTON_RIGHT))
        assertEquals(KeyCodes.MOUSE_BUTTON_LEFT, mouse(1).toCode())
        assertEquals(KeyCodes.KEY_Q, InputKey.parse("key.keyboard.q").toCode())
        assertNull(keyboard(300).toCode())
        for (code in KeyCodes.VALUES) {
            val key = InputKey.of(code)
            if (key.isUnbound) continue
            assertEquals(key, key.toCode()?.let { InputKey.of(it) }, code.name)
        }
    }

    @Test
    fun `display names`() {
        val language = mapOf("key.keyboard.unknown" to "Not Bound", "key.keyboard.f3" to "F3", "key.mouse.left" to "Left Button", "key.mouse" to "Button %1\$s")
        assertEquals("W", keyboard(26).displayName("w", language::get))
        assertEquals("Ä", keyboard(52).displayName("ä", language::get))
        assertEquals("F3", keyboard(60).displayName(null, language::get))
        assertEquals("Not Bound", keyboard(0).displayName("x", language::get))
        assertEquals("Left Button", mouse(1).displayName(null, language::get))
        assertEquals("Button 5", mouse(5).displayName(null, language::get))
    }
}
