/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.input.key.manager.binding

import de.bixilon.kutil.os.OSTypes
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.narrator.NarratorHotkey
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.controlsProfile
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.create
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.dummy
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.dummy2
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.input.controls.KeyBindTable
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["input"])
class BindingManagerTest {

    fun `just register key binding`() {
        val input = create()
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) {}
    }

    fun `simple pressing`() {
        val input = create()
        var invoked = false
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { invoked = true }

        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertTrue(invoked)
    }

    fun `register press but do release`() {
        val input = create()
        var invoked = false
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)

        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { invoked = true }

        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
        assertFalse(invoked)
    }

    fun `register multiple key bindings`() {
        val input = create()
        var correct = 0
        var wrong = 0

        input.bindings.register(dummy.prefix("0"), KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { correct++ }
        input.bindings.register(dummy.prefix("1"), KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_2)))) { wrong++ }
        input.bindings.register(dummy.prefix("2"), KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_3)))) { wrong++ }
        input.bindings.register(dummy.prefix("3"), KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_4)))) { wrong++ }

        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)

        assertEquals(correct, 1)
        assertEquals(wrong, 0)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        assertEquals(correct, 1)
        assertEquals(wrong, 1)
    }

    fun `register multiple callbacks`() {
        val input = create()
        var a = 0
        var b = 0

        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { a++ }
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_2)))) { b++ }

        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)

        assertEquals(a, 1)
        assertEquals(b, 1)
    }

    fun `check press binding`() {
        val input = create()

        input.bindings.registerCheck(dummy to KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1))))
        assertFalse(input.bindings.isDown(dummy))
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertFalse(input.bindings.isDown(dummy))
    }

    fun `check change binding`() {
        val input = create()

        input.bindings.registerCheck(dummy to KeyBinding(mapOf(KeyActions.CHANGE to setOf(KeyCodes.KEY_1))))
        assertFalse(input.bindings.isDown(dummy))
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertTrue(input.bindings.isDown(dummy))
    }


    fun `ignore if consumer is set`() {
        val input = create()

        var invoked = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { invoked++ }
        input.handler.handler = InputTestUtil.Handler
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(invoked, 0)
    }

    fun `consumer set and ignore that`() {
        val input = create()

        var invoked = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)), ignoreConsumer = true)) { invoked++ }
        input.handler.handler = InputTestUtil.Handler
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(invoked, 1)
    }


    fun `skip next char if opened via keybinding`() {
        val input = create()

        var pressed: Int? = null
        val handler = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { input.handler.handler = handler }
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertNull(pressed)
        input.simulate(10)
        assertNull(pressed)
        input.simulate(12)
        assertEquals(pressed, 12)
    }

    fun `don't skip unprintable skip next char if opened via keybinding`() {
        val input = create()

        var pressed: Int? = null
        val handler = object : InputHandler {
            override fun onCharPress(char: Int): Boolean {
                pressed = char
                return true
            }
        }
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_ESCAPE)))) { input.handler.handler = handler }
        input.simulate(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        assertNull(pressed)
        input.simulate(10)
        assertEquals(pressed, 10)
    }

    fun `unpress key combination if handler was set`() {
        val input = create()

        var state = false
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.CHANGE to setOf(KeyCodes.KEY_1)))) { state = it }
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertTrue(state)
        input.handler.handler = InputTestUtil.Handler
        assertFalse(state)
    }

    fun `press key before modifier`() {
        val input = create()

        var pressed = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1), KeyActions.MODIFIER to setOf(KeyCodes.KEY_2)))) { pressed++ }
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(pressed, 0)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        assertEquals(pressed, 0)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.RELEASE)
        assertEquals(pressed, 0)
    }

    fun `press modifier before key`() {
        val input = create()

        var pressed = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_1), KeyActions.MODIFIER to setOf(KeyCodes.KEY_2)))) { pressed++ }
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        assertEquals(pressed, 0)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(pressed, 1)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.RELEASE)
        assertEquals(pressed, 1)
    }

    fun `release alone toggles`() {
        val input = create()

        var toggled = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.RELEASE to setOf(KeyCodes.KEY_F3)))) { toggled++ }
        input.bindings.register(libreblock("combination"), KeyBinding(mapOf(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) {}
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        assertEquals(toggled, 0)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(toggled, 1)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(toggled, 2)
    }

    fun `release after another key does not toggle`() {
        val input = create()

        var toggled = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.RELEASE to setOf(KeyCodes.KEY_F3)))) { toggled++ }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(toggled, 0)
    }

    fun `release with a key held from before toggles`() {
        val input = create()

        var toggled = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.RELEASE to setOf(KeyCodes.KEY_F3)))) { toggled++ }
        input.simulate(KeyCodes.KEY_W, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.REPEAT)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(toggled, 1)
    }

    fun `a press binding on a combination modifier acts on release unless the combination ran`() {
        val input = create()
        var alone = 0
        var combination = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_F4)))) { if (it) alone++ }
        input.bindings.register(libreblock("combination"), KeyBinding(mapOf(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { if (it) combination++ }

        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.REPEAT)
        assertEquals(alone, 0)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertEquals(alone, 1)
        assertEquals(input.bindings.presses(dummy), 1)

        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertEquals(combination, 1)
        assertEquals(alone, 1)

        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_2, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertEquals(alone, 2)
    }

    fun `key repeat reaches debug combinations that ignore the screen`() {
        val input = create()
        var actions = 0
        input.bindings.registerCheck(BindingsManager.DEBUG_MODIFIER to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3)))
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_1)), ignoreConsumer = true)) { actions++ }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.REPEAT)
        assertEquals(actions, 2)
    }

    fun `narrator hotkey repeat cycles while a screen is open`() {
        val input = create()
        var cycles = 0
        var screenCycles = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.MODIFIER to setOf(KeyCodes.KEY_LEFT_CONTROL), KeyActions.PRESS to setOf(KeyCodes.KEY_B)), ignoreConsumer = true)) { if (it) cycles++ }
        input.bindings.register(dummy.prefix("screen"), KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_B)))) { if (it) screenCycles++ }
        input.handler.handler = InputTestUtil.Handler
        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.REPEAT)
        assertEquals(cycles, 2)
        assertEquals(screenCycles, 0)
    }

    fun `screen ignoring keys without a modifier do not repeat`() {
        for (handler in listOf(null, InputTestUtil.Handler)) {
            val input = create()
            var fullscreen = 0
            var back = 0
            input.bindings.register(dummy.prefix("fullscreen"), KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_F11)), ignoreConsumer = true)) { if (it) fullscreen++ }
            input.bindings.register(dummy.prefix("back"), KeyBinding(mapOf(KeyActions.PRESS to setOf(KeyCodes.KEY_ESCAPE)), ignoreConsumer = true)) { if (it) back++ }
            input.handler.handler = handler
            input.simulate(KeyCodes.KEY_F11, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_F11, KeyChangeTypes.REPEAT)
            input.simulate(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
            input.simulate(KeyCodes.KEY_ESCAPE, KeyChangeTypes.REPEAT)
            assertEquals(fullscreen, 1)
            assertEquals(back, 1)
        }
    }

    fun `narrator hotkey cycles once with either or both control keys`() {
        val input = create()
        var cycles = 0
        input.bindings.register(NarratorHotkey.BINDING, NarratorHotkey.binding(OSTypes.LINUX)) { if (it) cycles++ }

        input.simulate(KeyCodes.KEY_RIGHT_CONTROL, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.RELEASE)
        assertEquals(cycles, 1)

        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.RELEASE)
        assertEquals(cycles, 2)

        input.simulate(KeyCodes.KEY_RIGHT_CONTROL, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.RELEASE)
        assertEquals(cycles, 3)

        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        assertEquals(cycles, 3)
    }

    fun `narrator hotkey takes the B of the keyboard layout`() {
        val input = create()
        var cycles = 0
        input.bindings.register(NarratorHotkey.BINDING, NarratorHotkey.binding(OSTypes.LINUX)) { if (it) cycles++ }
        (input.context.window as DummyWindow).layout = mapOf(KeyCodes.KEY_N to "b", KeyCodes.KEY_B to "x")
        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.RELEASE)
        assertEquals(cycles, 0)
        input.simulate(KeyCodes.KEY_N, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_N, KeyChangeTypes.REPEAT)
        assertEquals(cycles, 2)
    }

    private fun InputManager.tap(code: KeyCodes) {
        simulate(code, KeyChangeTypes.PRESS)
        simulate(code, KeyChangeTypes.RELEASE)
    }

    fun `a narrator hotkey the player rebound keeps its physical key`() {
        val input = create()
        var cycles = 0
        input.controlsProfile().bindings[NarratorHotkey.BINDING] = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_LEFT_CONTROL), KeyActions.PRESS to setOf(KeyCodes.KEY_M))
        input.bindings.register(NarratorHotkey.BINDING, NarratorHotkey.binding(OSTypes.LINUX)) { if (it) cycles++ }
        (input.context.window as DummyWindow).layout = mapOf(KeyCodes.KEY_N to "m", KeyCodes.KEY_M to "x", KeyCodes.KEY_V to "b")
        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_N)
        input.tap(KeyCodes.KEY_V)
        assertEquals(cycles, 0)
        input.tap(KeyCodes.KEY_M)
        assertEquals(cycles, 1)
    }

    fun `the layout narrator chord leaves press and held bindings on the same physical key active`() {
        val input = create()
        var cycles = 0
        var plain = 0
        input.bindings.register(dummy, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_N))) { if (it) plain++ }
        input.bindings.registerCheck(dummy2 to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_N)))
        input.bindings.register(NarratorHotkey.BINDING, NarratorHotkey.binding(OSTypes.LINUX)) { if (it) cycles++ }
        (input.context.window as DummyWindow).layout = mapOf(KeyCodes.KEY_N to "b", KeyCodes.KEY_B to "x")
        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_N, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_N, KeyChangeTypes.REPEAT)
        assertTrue(dummy2 in input.bindings)
        assertEquals(input.bindings.presses(dummy2), 2)
        assertEquals(cycles, 2)
        assertEquals(plain, 2)
        input.simulate(KeyCodes.KEY_N, KeyChangeTypes.RELEASE)
        assertFalse(dummy2 in input.bindings)
        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.RELEASE)
        input.tap(KeyCodes.KEY_N)
        assertEquals(cycles, 2)
        assertEquals(plain, 3)
    }

    fun `narrator hotkey is one saved binding and no controls screen entry`() {
        val input = create()
        input.bindings.register(NarratorHotkey.BINDING, NarratorHotkey.binding(OSTypes.LINUX)) {}
        assertEquals(input.controlsProfile().bindings.keys, setOf(NarratorHotkey.BINDING))
        assertEquals(input.bindings.names(), setOf(NarratorHotkey.BINDING))
        assertFalse(NarratorHotkey.BINDING in OptionKeys.BINDINGS.values)
        assertTrue(KeyBindTable.ENTRIES.none { OptionKeys.BINDINGS[it.id] == NarratorHotkey.BINDING })
    }

    fun `a modifier on one side also accepts the other side`() {
        val input = create()
        var shifted = 0
        input.bindings.register(dummy, KeyBinding(mapOf(KeyActions.MODIFIER to setOf(KeyCodes.KEY_LEFT_SHIFT, KeyCodes.KEY_F4), KeyActions.PRESS to setOf(KeyCodes.KEY_1)))) { if (it) shifted++ }
        input.simulate(KeyCodes.KEY_RIGHT_SHIFT, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(shifted, 0)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(shifted, 1)
    }
}
