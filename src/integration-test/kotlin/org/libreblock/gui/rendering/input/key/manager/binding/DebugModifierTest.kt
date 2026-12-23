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

import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.controlsProfile
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.create
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.stubOverlay
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["input"])
class DebugModifierTest {
    private var overlay = 0
    private var hitboxes = 0
    private var drops = 0

    private fun input(): InputManager {
        overlay = 0; hitboxes = 0; drops = 0
        val input = create()
        input.bindings.registerCheck(BindingsManager.DEBUG_MODIFIER to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3)))
        input.bindings.register(BindingsManager.DEBUG_OVERLAY, KeyBinding(KeyActions.RELEASE to setOf(KeyCodes.KEY_F3))) { overlay++ }
        input.bindings.register(libreblock("toggle_hitboxes"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.STICKY to setOf(KeyCodes.KEY_B))) { hitboxes++ }
        input.bindings.register(libreblock("drop_item"), KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_Q))) { drops++ }
        return input
    }

    private fun InputManager.tap(code: KeyCodes) {
        simulate(code, KeyChangeTypes.PRESS)
        simulate(code, KeyChangeTypes.RELEASE)
    }

    fun `F3 alone toggles the overlay on release`() {
        val input = input()
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        assertEquals(overlay, 0)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(overlay, 1)
    }

    fun `F3 and B toggles hitboxes but not the overlay`() {
        val input = input()
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_B)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(hitboxes, 1)
        assertEquals(overlay, 0)
    }

    fun `F3 with a non-debug key still toggles the overlay`() {
        val input = input()
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_Q)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(drops, 1)
        assertEquals(overlay, 1)
    }

    fun `the mark is cleared by the next F3 press`() {
        val input = input()
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_B)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        input.tap(KeyCodes.KEY_F3)
        assertEquals(overlay, 1)
    }

    fun `chords use the bound debug modifier`() {
        val input = create()
        var hitboxes = 0
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F4))) {}
        input.bindings.register(libreblock("toggle_hitboxes"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_B))) { hitboxes++ }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        assertEquals(hitboxes, 0)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        assertEquals(hitboxes, 1)
    }

    fun `a chord with Shift needs Shift and runs with the chord without it`() {
        val input = create()
        var plain = 0
        var shifted = 0
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        input.bindings.register(libreblock("debug_profiling"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_L))) { plain++ }
        input.bindings.register(libreblock("shifted"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3, KeyCodes.KEY_LEFT_SHIFT), KeyActions.PRESS to setOf(KeyCodes.KEY_L))) { shifted++ }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_L)
        assertEquals(plain to shifted, 1 to 0)
        input.simulate(KeyCodes.KEY_RIGHT_SHIFT, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_L)
        assertEquals(plain to shifted, 2 to 1)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        input.tap(KeyCodes.KEY_L)
        assertEquals(plain to shifted, 2 to 1)
    }

    fun `a saved chord keeps its Shift when the default has none`() {
        val input = create()
        val name = libreblock("debug_smart_culling")
        var runs = 0
        input.controlsProfile().bindings[name] = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3, KeyCodes.KEY_LEFT_SHIFT), KeyActions.PRESS to setOf(KeyCodes.KEY_P))
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        input.bindings.register(name, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_K))) { runs++ }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_P)
        assertEquals(runs, 0)
        input.simulate(KeyCodes.KEY_RIGHT_SHIFT, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_P)
        assertEquals(runs, 1)
    }

    fun `a split overlay key toggles on press and not on repeat`() {
        val input = create()
        var toggles = 0
        input.onDebugOverlayToggle = { toggles++ }
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F4))) {}
        input.bindings.register(BindingsManager.DEBUG_OVERLAY, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F5))) {}
        input.simulate(KeyCodes.KEY_F5, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F5, KeyChangeTypes.REPEAT)
        input.simulate(KeyCodes.KEY_F5, KeyChangeTypes.RELEASE)
        assertEquals(toggles, 1)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertEquals(toggles, 1)
    }

    fun `a shared rebindable key toggles on release unless a chord ran`() {
        val input = create()
        var toggles = 0
        var hitboxes = 0
        input.onDebugOverlayToggle = { toggles++ }
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F4))) {}
        input.bindings.register(BindingsManager.DEBUG_OVERLAY, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F4))) {}
        input.bindings.register(libreblock("toggle_hitboxes"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_B))) { hitboxes++ }
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.RELEASE)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertEquals(toggles, 0)
        assertEquals(hitboxes, 1)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
        assertEquals(toggles, 1)
    }

    fun `rebinding the debug modifier does not rewrite the saved chords`() {
        val session = createSession()
        session::profiles.forceSet(createProfiles())
        val input = GuiRenderTestUtil.create(session).context.input
        val chord = libreblock("toggle_hitboxes")
        var hitboxes = 0
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        input.bindings.register(chord, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_B))) { hitboxes++ }
        val profile = input.controlsProfile()
        assertEquals(profile.bindings[chord]?.action?.get(KeyActions.MODIFIER), setOf(KeyCodes.KEY_F3))
        profile.bindings[BindingsManager.DEBUG_MODIFIER] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F4))
        assertEquals(profile.bindings[chord]?.action?.get(KeyActions.MODIFIER), setOf(KeyCodes.KEY_F3))
        input.simulate(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_B, KeyChangeTypes.PRESS)
        assertEquals(hitboxes, 1)
    }

    fun `a chord whose condition fails does not stop the overlay toggle`() {
        val input = input()
        var copies = 0
        input.bindings.register(libreblock("debug_copy_location"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_C)), debugAction = { false }) { copies++ }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_C)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(copies, 1)
        assertEquals(overlay, 1)
    }

    fun `a chord whose condition fails leaves the key to its bindings`() {
        val input = input()
        val toolbar = libreblock("save_toolbar_activator")
        var allowed = false
        var actions = 0
        input.bindings.registerCheck(toolbar to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_C)))
        input.bindings.register(libreblock("quick_actions"), KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_G))) { actions++ }
        input.bindings.register(BindingsManager.DEBUG_CRASH, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.CHANGE to setOf(KeyCodes.KEY_C)), debugAction = { false }) {}
        for ((name, key) in listOf("debug_copy_location" to KeyCodes.KEY_C, "toggle_chunk_borders" to KeyCodes.KEY_G)) {
            input.bindings.register(libreblock(name), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(key)), debugAction = { allowed }) {}
        }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
        assertTrue(toolbar in input.bindings)
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
        assertFalse(toolbar in input.bindings)
        input.tap(KeyCodes.KEY_G)
        assertEquals(actions, 1)

        allowed = true
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
        assertFalse(toolbar in input.bindings)
        input.simulate(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
        input.tap(KeyCodes.KEY_G)
        assertEquals(actions, 1)
    }

    fun `a handled global key reaches neither the screen nor other bindings`() {
        val input = create()
        input.context::input.forceSet(input)
        input.context::queue.forceSet(Queue())
        DefaultKeyBindings.register(input.context)
        input.bindings.registerCheck(BindingsManager.DEBUG_MODIFIER to KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3)))
        var other = 0
        var screen = 0
        input.bindings.register(libreblock("on_f2"), KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F2), ignoreConsumer = true)) { other++ }
        input.handler.handler = object : InputHandler {
            override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
                if (code == KeyCodes.KEY_F2) screen++
                return false
            }
        }
        input.tap(KeyCodes.KEY_F2)
        assertEquals(other, 0)
        assertEquals(screen, 1)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_F2)
        assertEquals(other, 1)
    }

    fun `a screen opened by F3 and F4 releases the debug modifier for chords and global keys`() {
        val input = input()
        input.context::input.forceSet(input)
        input.context::queue.forceSet(Queue())
        DefaultKeyBindings.register(input.context)
        input.bindings.register(libreblock("debug_switch_gamemode"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_F4))) {
            input.handler.handler = screen({ _, _ -> false })
        }

        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_F4)
        assertNotNull(input.handler.handler)
        assertTrue(input.isKeyDown(KeyCodes.KEY_F3))
        input.tap(KeyCodes.KEY_B)
        assertEquals(hitboxes, 0)
        input.tap(KeyCodes.KEY_F2)
        assertTrue(input.globalKeyHandled)

        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.REPEAT)
        input.tap(KeyCodes.KEY_B)
        assertEquals(hitboxes, 1)
    }

    private fun screen(takes: (KeyCodes, KeyChangeTypes) -> Boolean, seen: MutableList<Pair<KeyCodes, KeyChangeTypes>> = mutableListOf()) = object : InputHandler {
        override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
            seen += code to change
            return takes(code, change)
        }
    }

    fun `a screen that takes a rebound overlay Tab keeps the overlay`() {
        val input = create()
        var toggles = 0
        input.onDebugOverlayToggle = { toggles++ }
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        input.bindings.register(BindingsManager.DEBUG_OVERLAY, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_TAB))) {}
        input.handler.handler = screen({ code, _ -> code == KeyCodes.KEY_TAB })
        input.tap(KeyCodes.KEY_TAB)
        assertEquals(toggles, 0)
        input.handler.handler = screen({ _, _ -> false })
        input.tap(KeyCodes.KEY_TAB)
        assertEquals(toggles, 1)
    }

    fun `the overlay bound to B toggles before the F3 and B hitboxes chord reads it`() {
        val input = create()
        var toggles = 0
        var seenByHitboxes = -1
        input.onDebugOverlayToggle = { toggles++ }
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        input.bindings.register(BindingsManager.DEBUG_OVERLAY, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_B))) {}
        input.bindings.register(libreblock("toggle_hitboxes"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_B))) { seenByHitboxes = toggles }
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.tap(KeyCodes.KEY_B)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertEquals(toggles, 1)
        assertEquals(seenByHitboxes, 1)
    }

    fun `a release the screen takes ends the use of F3 as a modifier`() {
        val input = input()
        input.handler.handler = screen({ code, change -> code == KeyCodes.KEY_F3 && change == KeyChangeTypes.RELEASE })
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
        input.markDebugUsed()
        assertTrue(input.debugModifierUsed)
        input.simulate(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        assertFalse(input.debugModifierUsed)
        assertEquals(overlay, 0)
    }

    fun `under the reload overlay keys reach the screen and the overlay toggle, mouse buttons and typed text do not`() {
        val input = create()
        var toggles = 0
        input.onDebugOverlayToggle = { toggles++ }
        input.bindings.register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        input.bindings.register(BindingsManager.DEBUG_OVERLAY, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        val seen = mutableListOf<Pair<KeyCodes, KeyChangeTypes>>()
        var chars = 0
        input.handler.handler = object : InputHandler {
            override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
                seen += code to change
                return false
            }

            override fun onCharPress(char: Int): Boolean {
                chars++
                return true
            }
        }
        input.stubOverlay(true)
        try {
            input.tap(KeyCodes.KEY_TAB)
            input.tap(KeyCodes.KEY_F3)
            input.simulate(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
            input.simulate('a'.code)
        } finally {
            input.stubOverlay(false)
        }
        assertEquals(seen.filter { it.second == KeyChangeTypes.PRESS }.map { it.first }, listOf(KeyCodes.KEY_TAB, KeyCodes.KEY_F3))
        assertEquals(toggles, 1)
        assertEquals(chars, 0)
    }
}
