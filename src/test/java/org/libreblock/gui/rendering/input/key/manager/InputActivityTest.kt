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

package org.libreblock.gui.rendering.input.key.manager

import org.junit.jupiter.api.Test
import org.libreblock.config.options.OptionsSpec
import kotlin.test.assertEquals

class InputActivityTest {

    private fun limit(activity: InputActivity) = OptionsSpec.framerateLimit(120, true, false, activity.idle(), true, false)

    @Test
    fun `inactivity counts from zero until the first input`() {
        var now = 70_001L
        val activity = InputActivity { now }
        assertEquals(0L, activity.latest)
        assertEquals(30, limit(activity))
        now = 610_001L
        assertEquals(10, limit(activity))
        activity.input()
        assertEquals(610_001L, activity.latest)
        assertEquals(120, limit(activity))
        now = 670_001L
        assertEquals(120, limit(activity))
        now = 670_002L
        assertEquals(30, limit(activity))
    }
}
