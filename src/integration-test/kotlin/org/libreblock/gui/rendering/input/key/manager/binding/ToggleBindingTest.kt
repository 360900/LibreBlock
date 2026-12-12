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

package org.libreblock.gui.rendering.input.key.manager.binding

import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.create
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["input"])
class ToggleBindingTest {
    private val InputManager.profile: ControlsProfile get() = BindingsManager::class.java.getDeclaredField("profile").apply { isAccessible = true }[bindings] as ControlsProfile

    private fun InputManager.sneak() = bindings.registerCheck(BindingsManager.SNEAK to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_SHIFT)))

    fun `toggle sneak flips on press`() {
        val input = create()
        input.profile.toggle.sneak = true
        input.sneak()
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        assertTrue(BindingsManager.SNEAK in input.bindings)
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)
        assertTrue(BindingsManager.SNEAK in input.bindings)
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        assertFalse(BindingsManager.SNEAK in input.bindings)
    }

    fun `key repeat counts as a toggle press`() {
        val input = create()
        input.profile.toggle.sneak = true
        input.sneak()
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.REPEAT)
        assertFalse(BindingsManager.SNEAK in input.bindings)
    }

    fun `toggled sneak is restored after a screen`() {
        val input = create()
        input.profile.toggle.sneak = true
        input.sneak()
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)
        input.handler.handler = InputTestUtil.Handler
        assertFalse(BindingsManager.SNEAK in input.bindings)
        input.handler.handler = null
        input.bindings.capture(true)
        assertTrue(BindingsManager.SNEAK in input.bindings)
    }

    fun `held sneak is re-read when the pointer is captured`() {
        val input = create()
        input.sneak()
        input.handler.handler = InputTestUtil.Handler
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        assertFalse(BindingsManager.SNEAK in input.bindings)
        input.handler.handler = null
        input.bindings.capture(true)
        assertTrue(BindingsManager.SNEAK in input.bindings)
    }

    fun `no re-read on macOS`() {
        val input = create()
        input.sneak()
        input.handler.handler = InputTestUtil.Handler
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        input.handler.handler = null
        input.bindings.capture(false)
        assertFalse(BindingsManager.SNEAK in input.bindings)
    }

    fun `toggled mouse attack stays up after a screen`() {
        val input = create()
        input.profile.toggle.attack = true
        var attack = false
        input.bindings.register(BindingsManager.ATTACK, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.MOUSE_BUTTON_LEFT))) { attack = it }
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        assertTrue(attack)
        input.handler.handler = InputTestUtil.Handler
        assertFalse(attack)
        input.handler.handler = null
        input.bindings.capture(true)
        assertFalse(attack)
    }

    fun `toggled attack bound to a keyboard key is restored`() {
        val input = create()
        input.profile.toggle.attack = true
        input.bindings.registerCheck(BindingsManager.ATTACK to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_K)))
        input.simulate(KeyCodes.KEY_K, KeyChangeTypes.PRESS)
        input.handler.handler = InputTestUtil.Handler
        input.handler.handler = null
        input.bindings.capture(true)
        assertTrue(BindingsManager.ATTACK in input.bindings)
    }

    fun `toggled use is never restored`() {
        val input = create()
        input.profile.toggle.use = true
        input.bindings.registerCheck(BindingsManager.USE to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_K)))
        input.simulate(KeyCodes.KEY_K, KeyChangeTypes.PRESS)
        input.handler.handler = InputTestUtil.Handler
        input.handler.handler = null
        input.bindings.capture(true)
        assertFalse(BindingsManager.USE in input.bindings)
    }

    fun `hold mode releases on key release`() {
        val input = create()
        input.sneak()
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)
        assertTrue(BindingsManager.SNEAK in input.bindings)
        input.simulate(KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)
        assertFalse(BindingsManager.SNEAK in input.bindings)
    }

    fun `held sprint on Control goes down with the Control+B narrator combination registered`() {
        val input = create()
        input.bindings.registerCheck(
            BindingsManager.SPRINT to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_CONTROL)),
            InputTestUtil.dummy to KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_LEFT_CONTROL), KeyActions.PRESS to setOf(KeyCodes.KEY_B), ignoreConsumer = true),
        )
        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        assertTrue(BindingsManager.SPRINT in input.bindings)
        input.simulate(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.RELEASE)
        assertFalse(BindingsManager.SPRINT in input.bindings)
    }

    fun `key repeat counts as a press`() {
        val input = create()
        var drops = 0
        input.bindings.register(InputTestUtil.dummy, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_Q))) { drops++ }
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.REPEAT)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.REPEAT)
        assertEquals(drops, 3)
    }

    fun `every press is counted once, also the toggle press that sets the binding up`() {
        val input = create()
        input.profile.toggle.use = true
        input.bindings.registerCheck(BindingsManager.USE to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_U)))
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.PRESS)
        assertFalse(BindingsManager.USE in input.bindings)
        assertEquals(input.bindings.presses(BindingsManager.USE), 2)
        assertTrue(input.bindings.consumePress(BindingsManager.USE))
        assertTrue(input.bindings.consumePress(BindingsManager.USE))
        assertFalse(input.bindings.consumePress(BindingsManager.USE))
    }

    fun `presses and repeats between ticks add up until taken`() {
        val input = create()
        input.bindings.registerCheck(InputTestUtil.dummy to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_Q)))
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.REPEAT)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.PRESS)
        assertEquals(input.bindings.presses(InputTestUtil.dummy), 3)
    }

    fun `a screen clears pending presses except those of toggle-capable bindings and sees no new ones`() {
        val input = create()
        input.bindings.registerCheck(BindingsManager.USE to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_U)), InputTestUtil.dummy to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_Q)))
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.RELEASE)
        input.handler.handler = InputTestUtil.Handler
        assertEquals(input.bindings.presses(BindingsManager.USE), 1)
        assertEquals(input.bindings.presses(InputTestUtil.dummy), 0)
        input.simulate(KeyCodes.KEY_Q, KeyChangeTypes.PRESS)
        assertEquals(input.bindings.presses(InputTestUtil.dummy), 0)
    }

    fun `key repeat of a held use counts as a press`() {
        val input = create()
        var presses = 0
        input.bindings.register(BindingsManager.USE, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_U))) { if (it) presses++ }
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.REPEAT)
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.REPEAT)
        assertEquals(presses, 3)
        assertTrue(BindingsManager.USE in input.bindings)
        input.simulate(KeyCodes.KEY_U, KeyChangeTypes.RELEASE)
        assertFalse(BindingsManager.USE in input.bindings)
    }
}
