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

package org.libreblock.gui

import org.junit.jupiter.api.Test
import org.libreblock.config.options.OptionsSpec
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RenderLoopPaceTest {
    @Test
    fun `a minimised window does not slow a reload down`() {
        assertTrue(RenderLoop.paced(OptionsSpec.IDLE_FPS, applying = false))
        assertFalse(RenderLoop.paced(OptionsSpec.IDLE_FPS, applying = true))
        assertTrue(RenderLoop.paced(60, applying = true))
        assertFalse(RenderLoop.paced(OptionsSpec.UNLIMITED_FPS, applying = false))
    }
}
