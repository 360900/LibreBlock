/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.frame

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LostFocusPauseTest {

    @Test
    fun `pauses strictly after 500 ms unfocused`() {
        val pause = LostFocusPause().apply { lastActive = 1_000L }
        assertFalse(pause.shouldPause(1_500L, focused = false, enabled = true))
        assertTrue(pause.shouldPause(1_501L, focused = false, enabled = true))
    }

    @Test
    fun `focused or disabled updates last active timestamp`() {
        val pause = LostFocusPause().apply { lastActive = 1_000L }
        assertFalse(pause.shouldPause(2_000L, focused = true, enabled = true))
        assertEquals(2_000L, pause.lastActive)

        assertFalse(pause.shouldPause(3_000L, focused = false, enabled = false))
        assertEquals(3_000L, pause.lastActive)

        assertFalse(pause.shouldPause(3_500L, focused = false, enabled = true))
        assertTrue(pause.shouldPause(3_501L, focused = false, enabled = true))
    }
}
