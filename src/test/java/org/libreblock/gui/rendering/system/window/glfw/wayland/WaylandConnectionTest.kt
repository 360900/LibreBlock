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

import com.sun.jna.Pointer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.util.system.clipboard.WaylandClipboard
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@EnabledOnOs(OS.LINUX)
@Timeout(20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD) // a wait without an end would hang the run
class WaylandConnectionTest {
    private val FakeCompositor.address get() = Pointer.nativeValue(display)

    @Test
    fun `a stopped compositor ends the start`() {
        FakeCompositor().use {
            it.running = false
            assertThrows<IllegalStateException> { WaylandConnection(it.address, patience = 100L) }
        }
    }

    @Test
    fun `a stopped compositor does not hold up the exit`() {
        FakeCompositor("wl_seat").use {
            val connection = WaylandConnection(it.address, patience = 100L)
            assertTrue(connection.settle())
            it.running = false
            assertFalse(connection.settle())
            connection.close()
        }
    }

    @Test
    fun `globals are found by their name`() {
        FakeCompositor("wl_output", "wl_seat").use {
            val connection = WaylandConnection(it.address)
            assertEquals(listOf(3, 0), listOf("wl_seat", "wl_shm").map(connection::version))
            assertEquals(0L, connection.bind("wl_shm", 1))
            connection.bind("wl_seat", 1)
            connection.settle()
            assertEquals(listOf("wl_seat"), it.bound)
            connection.close()
        }
    }

    @Test
    fun `a seat that appears later has a clipboard`() {
        FakeCompositor("wl_data_device_manager").use {
            val client = WaylandClient(it.address, it.address)
            assertNull(WaylandClipboard.current)
            it.offer("wl_seat")
            it.poll()
            client.dispatch()
            val clipboard = assertNotNull(WaylandClipboard.current)
            assertNull(clipboard.request().join())
            it.offer("wl_seat")
            it.poll()
            client.dispatch()
            assertEquals(clipboard, WaylandClipboard.current)
            it.poll()
            assertEquals(listOf("wl_seat", "wl_data_device_manager"), it.bound)
            client.close()
            assertNull(WaylandClipboard.current)
        }
    }

    @Test
    fun `a lost connection is no event to wait for`() {
        FakeCompositor().use {
            val connection = WaylandConnection(it.address)
            it.offer("wl_seat")
            it.end()
            it.poll() // the event is read, but not handled yet
            assertFalse(connection.lost)
            assertFalse(connection.await(1000))
            assertTrue(connection.lost)
            connection.close()
        }
    }
}
