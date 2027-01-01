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

package org.libreblock.client.crash

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CrashNamesTest {

    @Test
    fun `names among the start options`() {
        val names = CrashNames.collect(listOf(
            "--account", "Tester", "--username=Guest", "--quickPlaySingleplayer", "My\\u0020World", "--address", "tester.example.org:25566", "--quickPlayMultiplayer=example.net", "--connect", "--username",
        ))
        assertTrue(names.players.containsAll(setOf("Tester", "Guest")))
        assertTrue(names.worlds.containsAll(setOf("My\\u0020World", "My World")))
        assertEquals(setOf("tester.example.org:25566", "tester.example.org", "example.net"), names.addresses.filterTo(HashSet()) { "example" in it })
        assertTrue("--connect" !in names.players + names.worlds)
    }
}
