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

import de.bixilon.kutil.concurrent.queue.Queue
import org.junit.jupiter.api.Test
import org.lwjgl.openal.ALC10.alcOpenDevice
import org.lwjgl.system.MemoryUtil
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenALDevicesTest {

    @Test
    fun `a returning sound server can open with the same advertised devices`() {
        var available = false
        val system = object : OpenALBackend.Devices() {
            override fun list() = listOf("No Output")
            override fun default() = "No Output"
            override fun open(name: String?) = if (available) alcOpenDevice(null as String?) else MemoryUtil.NULL
        }
        val queue = Queue { it.run() }
        val backend = OpenALBackend({ error("No assets needed") }, queue, system = system)
        val engine = SoundEngine(SoundManager(), backend, { 1.0f })
        try {
            backend.open()
            assertFalse(backend.running)
            available = true

            engine.tick(paused = true)
            assertFalse(backend.running)
            queue.work()

            assertTrue(backend.running)
        } finally {
            backend.shutdown()
        }
    }

    @Test
    fun `opening a fallback does not ask the driver to open an absent preferred device`() {
        var advertised = listOf("Fallback")
        val attempts = mutableListOf<String?>()
        val system = object : OpenALBackend.Devices() {
            override fun list() = advertised
            override fun default() = "Fallback"
            override fun open(name: String?): Long {
                attempts += name
                return MemoryUtil.NULL
            }
        }
        val backend = OpenALBackend({ error("No assets needed") }, Queue(), preferred = { "Preferred" }, system = system)
        try {
            backend.open()
            assertEquals(listOf(null, "Fallback"), attempts)

            attempts.clear()
            advertised = listOf("Fallback", "Preferred")
            backend.open()
            assertEquals(listOf("Preferred", null, "Fallback"), attempts)
        } finally {
            backend.shutdown()
        }
    }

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
