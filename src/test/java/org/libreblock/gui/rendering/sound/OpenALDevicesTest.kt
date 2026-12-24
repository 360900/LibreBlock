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

package org.libreblock.gui.rendering.sound

import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.test.assertEquals

class OpenALDevicesTest {

    /** OpenAL builds the list again on every query and returns a pointer into it: a second query frees what the first one still reads. */
    @Test
    fun `threads listing the devices at once all read the whole list`() {
        val system = OpenALBackend.Devices()
        val expected = OpenALBackend.devices() to system.default()
        val seen = ConcurrentHashMap.newKeySet<Pair<List<String>, String?>>()
        List(2) { thread { repeat(200_000) { seen += OpenALBackend.devices() to system.default() } } }.forEach(Thread::join)
        assertEquals(setOf(expected), seen.toSet())
    }
}
