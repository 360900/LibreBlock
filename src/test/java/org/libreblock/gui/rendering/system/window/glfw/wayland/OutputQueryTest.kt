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

package org.libreblock.gui.rendering.system.window.glfw.wayland

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutputQueryTest {
    private var now = 0L
    private val query = OutputQuery { now }

    @Test
    fun `without vsync frames are asked for until one was shown`() {
        var asked: Long? = null
        var answers = 0
        while (now < 2_000L) { // a frame each ms, the screen takes every 16th
            if (asked != null) {
                val shown = asked % 16L == 0L
                query.answered(shown)
                if (shown) answers++
                asked = null
            }
            if (query.ask()) asked = now
            now++
        }
        assertTrue(answers in 6..8, "$answers")
    }

    @Test
    fun `frames that are never shown are not asked for all the time`() {
        var asked = 0
        while (now < 2_000L) {
            if (query.ask()) {
                asked++
                query.answered(false)
            }
            now++
        }
        assertTrue(asked in 500..1100, "$asked")
    }

    @Test
    fun `a question without an answer is given up`() {
        assertTrue(query.ask())
        now = 1_000L
        assertFalse(query.ask())
        now = 2_000L
        assertTrue(query.ask())
        assertEquals(false, query.ask())
    }
}
