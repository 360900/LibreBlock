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
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.input.key.DebugKeyBindings
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.create
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulateScroll
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.stubOverlay
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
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

    fun `a screen opened by a key gets every following key event`() {
        val input = create()

        val events = ArrayList<Pair<KeyCodes, KeyChangeTypes>>()
        val handler = object : InputHandler {
            override fun onKey(code: KeyCodes, change: KeyChangeTypes) = true.also { events += code to change }
        }
        input.bindings.register(InputTestUtil.dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_F4)))) { input.handler.handler = handler }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        assertEquals(events, emptyList<Pair<KeyCodes, KeyChangeTypes>>())
        val following = listOf(KeyCodes.KEY_F4 to KeyChangeTypes.REPEAT, KeyCodes.KEY_F3 to KeyChangeTypes.RELEASE, KeyCodes.KEY_F4 to KeyChangeTypes.RELEASE)
        for ((code, change) in following) input.simulate(code, change)
        assertEquals(events, following)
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

    fun `a game key pressed under the loading overlay acts once the overlay ends`() {
        val input = create()
        var opened = 0
        var held = false
        input.bindings.register(InputTestUtil.dummy, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_E))) { opened++ }
        input.bindings.register(InputTestUtil.dummy2, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_W))) { held = it }
        input.stubOverlay(true)
        input.simulate(KeyCodes.KEY_E, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_E, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_W, KeyChangeTypes.PRESS)
        assertTrue(held)
        input.bindings.runOverlayHeld()
        assertEquals(opened, 0)
        input.stubOverlay(false)
        input.bindings.runOverlayHeld()
        assertEquals(opened, 1)
        input.bindings.runOverlayHeld()
        assertEquals(opened, 1)
    }

    fun `a screen opening drops the game keys held by the loading overlay`() {
        val input = create()
        var opened = 0
        input.bindings.register(InputTestUtil.dummy, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_E))) { opened++ }
        input.stubOverlay(true)
        input.simulate(KeyCodes.KEY_E, KeyChangeTypes.PRESS)
        input.handler.handler = InputTestUtil.Handler
        input.stubOverlay(false)
        input.bindings.runOverlayHeld()
        assertEquals(opened, 0)
    }

    fun `closing a screen in an unfocused window does not capture the pointer`() {
        val input = create()
        (input.context.window as DummyWindow).focused = false
        input.handler.handler = InputTestUtil.Handler
        input.handler.handler = null
        assertEquals(input.context.window.cursorMode, CursorModes.NORMAL)
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertEquals(input.context.window.cursorMode, CursorModes.NORMAL)
    }

    fun `a mouse press with no screen captures the pointer and re-reads held keys`() {
        val input = create()
        input.bindings.registerCheck(BindingsManager.SNEAK to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_SHIFT)))
        (input.context.window as DummyWindow).focused = false
        input.handler.handler = InputTestUtil.Handler
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        input.handler.handler = null
        (input.context.window as DummyWindow).focused = true
        assertFalse(BindingsManager.SNEAK in input.bindings)
        input.simulate(KeyCodes.MOUSE_BUTTON_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(input.context.window.cursorMode, CursorModes.DISABLED)
        assertEquals(BindingsManager.SNEAK in input.bindings, PlatformInfo.OS != OSTypes.MAC)
    }

    fun `a click leaves the pointer released by the cursor mode key`() {
        val input = create()
        input.context::input.forceSet(input)
        DebugKeyBindings.register(input.context)
        val window = input.context.window
        fun toggle() {
            input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_M, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_M, KeyChangeTypes.RELEASE)
            input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        }
        fun click() {
            input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        }
        window.cursorMode = CursorModes.DISABLED
        toggle()
        assertEquals(window.cursorMode, CursorModes.NORMAL)
        click()
        click()
        assertEquals(window.cursorMode, CursorModes.NORMAL)
        toggle()
        assertEquals(window.cursorMode, CursorModes.DISABLED)
        // the release ended: a pointer lost otherwise is captured by a click again
        window.cursorMode = CursorModes.NORMAL
        click()
        assertEquals(window.cursorMode, CursorModes.DISABLED)
    }

    fun `closing a screen ends the pointer release of the cursor mode key`() {
        val input = create()
        val window = input.context.window
        window.cursorMode = CursorModes.DISABLED
        assertEquals(input.handler.toggleCursor(), CursorModes.NORMAL)
        input.handler.handler = InputTestUtil.Handler
        input.handler.handler = null
        assertEquals(window.cursorMode, CursorModes.DISABLED)
        window.cursorMode = CursorModes.NORMAL
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertEquals(window.cursorMode, CursorModes.DISABLED)
    }

    fun `a binding held by a mouse button released under the loading overlay stays down until its next release`() {
        val input = create()
        var down = false
        input.bindings.register(InputTestUtil.dummy, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_LEFT))) { down = it }
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        assertTrue(down)
        input.stubOverlay(true)
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertTrue(down)
        assertFalse(input.isKeyDown(KeyCodes.MOUSE_BUTTON_LEFT))
        input.stubOverlay(false)
        assertTrue(down)
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertFalse(down)
    }

    /** With a screen open, the F3 combinations run on the keys the screen does not take; other bindings see no press. */
    fun `debug chords run on keys an open screen does not take`() {
        val input = create()
        var chord = 0
        var plain = 0
        var take = false
        input.bindings.registerCheck(BindingsManager.DEBUG_MODIFIER to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3)))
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
