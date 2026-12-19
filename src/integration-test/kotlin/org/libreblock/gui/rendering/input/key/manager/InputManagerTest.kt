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

package org.libreblock.gui.rendering.input.key.manager

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.create
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulateScroll
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.stubOverlay
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.testng.Assert.*
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.milliseconds

@Test(groups = ["input"])
class InputManagerTest {

    fun `press key`() {
        val input = create()
        assertFalse(input.isKeyDown(KeyCodes.KEY_1))
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertTrue(input.isKeyDown(KeyCodes.KEY_1))
    }

    fun `release key again`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
        assertFalse(input.isKeyDown(KeyCodes.KEY_1))
    }

    fun `press multiple keys`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        assertTrue(input.isKeyDown(KeyCodes.KEY_1))
        assertTrue(input.isKeyDown(KeyCodes.KEY_2))
    }

    fun `areKeysDown but none pressed`() {
        val input = create()
        assertFalse(input.areKeysDown(KeyCodes.KEY_1, KeyCodes.KEY_2))
    }

    fun `areKeysDown but only partly pressed`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertFalse(input.areKeysDown(KeyCodes.KEY_1, KeyCodes.KEY_2))
    }

    fun `areKeysDown and all pressed`() {
        val input = create()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        assertTrue(input.areKeysDown(KeyCodes.KEY_1, KeyCodes.KEY_2))
    }

    fun `getLastPressed but not pressed at all`() {
        val input = create()
        assertNull(input.getLastPressed(KeyCodes.KEY_1))
    }

    fun `getLastPressed just now`() {
        val input = create()
        val time = now()
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertTrue(input.getLastPressed(KeyCodes.KEY_1)!! - time < 10.milliseconds)
    }

    fun `check char invoke`() {
        val input = create()

        var pressed: Int? = null
        input.handler.handler = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        input.simulate(123)
        assertEquals(pressed, 123)
    }

    fun `don't skip next char if just pushed and popped`() {
        val input = create()

        var pressed: Int? = null
        val handler1 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        val handler2 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char + 5000
                return true
            }
        }
        input.handler.handler = handler1
        input.handler.handler = null
        input.handler.handler = handler2
        input.simulate(123)
        assertEquals(pressed, 5123)
    }

    fun `don't skip next char if just pushed and popped and opened via key binding`() {
        val input = create()

        var pressed: Int? = null
        val handler1 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        val handler2 = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char + 5000
                return true
            }
        }
        input.bindings.register(InputTestUtil.dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { input.handler.handler = handler1 }
        input.handler.handler = handler1
        input.handler.handler = null
        input.handler.handler = handler2
        input.simulate(123)
        assertEquals(pressed, 5123)
    }

    fun `key that opens a handler swallows only its own char`() {
        val input = create()

        val typed = ArrayList<Int>()
        val handler = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                typed += char
                return true
            }
        }
        input.bindings.register(InputTestUtil.dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_T)))) { input.handler.handler = handler }
        input.simulate(KeyCodes.KEY_T, KeyChangeTypes.PRESS)
        input.simulate('t'.code)
        input.simulate(KeyCodes.KEY_T, KeyChangeTypes.RELEASE)
        input.simulate('h'.code)
        input.simulate('i'.code)
        assertEquals(typed, listOf('h'.code, 'i'.code))
    }

    fun `key that opens a handler without a char swallows no later char`() {
        val input = create()

        val typed = ArrayList<Int>()
        val handler = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                typed += char
                return true
            }
        }
        input.bindings.register(InputTestUtil.dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_T)))) { input.handler.handler = handler }
        input.simulate(KeyCodes.KEY_T, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_T, KeyChangeTypes.RELEASE)
        input.simulate('h'.code)
        input.simulate('i'.code)
        assertEquals(typed, listOf('h'.code, 'i'.code))
    }

    fun `check correct set of cursor mode`() {
        val input = create()

        input.context.window.cursorMode = CursorModes.DISABLED
        input.handler.handler = InputTestUtil.Handler
        assertEquals(input.context.window.cursorMode, CursorModes.NORMAL)
        input.handler.handler = null
        assertEquals(input.context.window.cursorMode, CursorModes.DISABLED)
    }

    fun `loading overlay blocks mouse buttons and text but not keys`() {
        val input = create()
        input.stubOverlay(true)
        var keys = 0
        var chars = 0
        var scrolls = 0
        input.handler.handler = object : InputHandler {
            override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean = true.also { keys++ }
            override fun onCharPress(char: Int): Boolean = true.also { chars++ }
            override fun onScroll(scrollOffset: Vec2f): Boolean = true.also { scrolls++ }
        }
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        input.simulate('a'.code)
        input.simulateScroll(de.bixilon.kmath.vec.vec2.f.UnsafeVec2f(0f, 1f))
        assertEquals(chars, 0)
        assertEquals(keys, 0)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(keys, 1)
        assertEquals(scrolls, 0)
    }

    fun `a held mouse button releases while the loading overlay is up`() {
        val input = create()
        var down = false
        input.bindings.register(InputTestUtil.dummy, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_LEFT))) { down = it }
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertTrue(down)
        input.stubOverlay(true)
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertFalse(down)
        assertFalse(input.isKeyDown(KeyCodes.MOUSE_BUTTON_LEFT))
    }

    /** With a screen open, the F3 combinations run on the keys the screen does not take; other bindings see no press. */
    fun `debug chords run on keys an open screen does not take`() {
        val input = create()
        var chord = 0
        var plain = 0
        var take = false
        input.bindings.register(InputTestUtil.dummy, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_H))) { chord++ }
        input.bindings.register(InputTestUtil.dummy2, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_J))) { plain++ }
        input.handler.handler = object : InputHandler {
            override fun onKey(code: KeyCodes, change: KeyChangeTypes) = take && code == KeyCodes.KEY_H
        }
        val observed = mutableListOf<Int>()
        val listener: () -> Unit = { observed += chord }
        var kept = 0
        val keptListener: () -> Unit = { kept++ }
        input.addDebugActionsListener(listener)
        input.addDebugActionsListener(listener)
        input.addDebugActionsListener(keptListener)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.REPEAT)
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.RELEASE)
        assertEquals(chord, 2)
        assertTrue(input.debugModifierUsed)
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.RELEASE)
        assertEquals(chord, 3)
        take = true
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_J, KeyChangeTypes.PRESS)
        assertEquals(chord, 3)
        assertEquals(plain, 0)
        assertEquals(observed, listOf(1, 2, 3))
        assertEquals(kept, 3)
        input.removeDebugActionsListener(listener)
        take = false
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_H, KeyChangeTypes.RELEASE)
        assertEquals(chord, 4)
        assertEquals(kept, 4)
        assertEquals(observed, listOf(1, 2, 3))
    }
}
