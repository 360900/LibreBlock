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
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.create
import org.libreblock.gui.rendering.input.key.manager.InputTestUtil.simulate
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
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
}
