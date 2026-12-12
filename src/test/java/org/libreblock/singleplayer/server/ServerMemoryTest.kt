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


package org.libreblock.singleplayer.server

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ServerMemoryTest {
    private val gib = 1024L * 1024 * 1024

    @Test
    fun `takes a quarter of the system memory within 1 to 4 GiB`() {
        assertEquals(1024, ServerMemory.heap(0, 2 * gib))
        assertEquals(2048, ServerMemory.heap(0, 8 * gib))
        assertEquals(3840, ServerMemory.heap(0, 15 * gib + gib / 2))
        assertEquals(4096, ServerMemory.heap(0, 64 * gib))
        assertEquals(1024, ServerMemory.heap(0, 0))
    }

    @Test
    fun `uses the configured heap`() {
        assertEquals(6000, ServerMemory.heap(6000, 8 * gib))
    }
}
