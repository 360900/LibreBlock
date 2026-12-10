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

package org.libreblock.singleplayer.runtime

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuntimeCompatibilityTest {

    @Test
    fun `matching protocols connect directly`() {
        val compatibility = RuntimeCompatibility.check(778, 778, 777)

        assertTrue(compatibility.isSupported)
        assertFalse(compatibility.requiresBridge)
        assertNull(compatibility.reason)
        assertNull(compatibility.recommendedAction)
    }

    @Test
    fun `current client connects directly`() {
        val compatibility = RuntimeCompatibility.check()

        assertEquals(778, compatibility.clientProtocol)
        assertEquals(778, RuntimeCompatibility.PUMPKIN_PROTOCOL)
        assertEquals("26.4", RuntimeCompatibility.PUMPKIN_VERSION)
        assertTrue(compatibility.isSupported)
        assertFalse(compatibility.requiresBridge)
        assertNull(compatibility.reason)
        assertNull(compatibility.recommendedAction)
    }

    @Test
    fun `protocol table knows current and previous game versions`() {
        assertEquals(778, RuntimeCompatibility.protocol("26.4"))
        assertEquals(777, RuntimeCompatibility.protocol("26.3"))
        assertNull(RuntimeCompatibility.protocol("26.2"))
    }

    @Test
    fun `future client is not supported`() {
        val compatibility = RuntimeCompatibility.check(779, 778, 777)

        assertFalse(compatibility.isSupported)
        assertFalse(compatibility.requiresBridge)
        assertTrue(compatibility.reason!!.contains("779"))
        assertNotNull(compatibility.recommendedAction)
    }

    @Test
    fun `older client is bridged`() {
        val compatibility = RuntimeCompatibility.check(765, 777, 777)

        assertTrue(compatibility.isSupported)
        assertTrue(compatibility.requiresBridge)
        assertNull(compatibility.reason)
    }

    @Test
    fun `newer bridge supports the client`() {
        val compatibility = RuntimeCompatibility.check(778, 777, 778)

        assertTrue(compatibility.isSupported)
        assertTrue(compatibility.requiresBridge)
    }
}
