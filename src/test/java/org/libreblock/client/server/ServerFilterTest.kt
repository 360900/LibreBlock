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

package org.libreblock.client.server

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ServerFilterTest {

    @Test
    fun `offline servers`() {
        assertTrue(ServerFilter(hideOffline = true).hides(offline = true, usedSlots = null, slots = null))
        assertFalse(ServerFilter(hideOffline = true).hides(offline = false, usedSlots = null, slots = null))
        assertFalse(ServerFilter().hides(offline = true, usedSlots = null, slots = null))
    }

    @Test
    fun `full servers`() {
        assertTrue(ServerFilter(hideFull = true).hides(offline = false, usedSlots = 10, slots = 10))
        assertFalse(ServerFilter(hideFull = true).hides(offline = false, usedSlots = 9, slots = 10))
        assertFalse(ServerFilter(hideFull = true).hides(offline = false, usedSlots = 10, slots = 0))
    }

    @Test
    fun `empty servers`() {
        assertTrue(ServerFilter(hideEmpty = true).hides(offline = false, usedSlots = 0, slots = 10))
        assertFalse(ServerFilter(hideEmpty = true).hides(offline = false, usedSlots = 1, slots = 10))
        assertFalse(ServerFilter(hideEmpty = true).hides(offline = false, usedSlots = 0, slots = 0))
    }
}
