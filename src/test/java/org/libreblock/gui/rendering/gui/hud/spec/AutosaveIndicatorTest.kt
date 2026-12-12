/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.spec

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** other/gaps-6 test vectors, Part 6. */
class AutosaveIndicatorTest {

    @Test
    fun `a remote client never draws the indicator`() {
        val indicator = HudSpec.SavingIndicator()
        repeat(1000) {
            indicator.tick(saving = false)
            assertFalse(indicator.drawn(option = true))
        }
    }

    @Test
    fun `a value left from a local world decays`() {
        val indicator = HudSpec.SavingIndicator()
        repeat(5) { indicator.tick(saving = true) }
        indicator.tick(saving = false)
        assertTrue(indicator.drawn(option = true))
        assertFalse(indicator.drawn(option = false))
        repeat(100) { indicator.tick(saving = false) }
        assertEquals(0, indicator.alpha(1.0f))
    }
}
