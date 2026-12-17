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

package org.libreblock.gui.rendering.input.key

import org.libreblock.config.options.GameOptionsManager
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** F11 flips the requested fullscreen state and the option; the window changes when the next frame applies it. */
@Test(groups = ["input"])
class FullscreenToggleTest {

    fun `f11 flips the option and the window follows on apply`() {
        val window = DummyWindow()
        val option = GameOptionsManager.options.fullscreen
        option.set(false)
        val requested = DefaultKeyBindings.toggleFullscreen(window, null)
        assertTrue(requested)
        assertTrue(option.value)
        assertFalse(window.fullscreen)
        assertFalse(DefaultKeyBindings.toggleFullscreen(window, requested))
        assertFalse(option.value)
        assertTrue(DefaultKeyBindings.applyFullscreen(window, true))
        assertTrue(window.fullscreen)
        assertFalse(DefaultKeyBindings.toggleFullscreen(window, null))
        assertTrue(DefaultKeyBindings.applyFullscreen(window, false))
        assertFalse(window.fullscreen)
        assertFalse(option.value)
    }

    fun `a failed fullscreen change reverts the option to the window state`() {
        val window = DummyWindow()
        window.fullscreenFails = true
        val option = GameOptionsManager.options.fullscreen
        option.set(false)
        val requested = DefaultKeyBindings.toggleFullscreen(window, null)
        assertTrue(option.value)
        assertFalse(DefaultKeyBindings.applyFullscreen(window, requested))
        assertFalse(window.fullscreen)
        assertFalse(option.value)
    }
}
