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

import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.glfw.PointerCursor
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
            val client = WaylandClient(it.address, it.address) {}
            assertNull(WaylandClipboard.current)
            it.offer("wl_seat")
            it.poll()
            client.poll {}
            val clipboard = assertNotNull(WaylandClipboard.current)
            assertNull(clipboard.request().join())
            it.offer("wl_seat")
            it.poll()
            client.poll {}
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

    @Test
    fun `the library gets to its timers although a frame read its events`() {
        FakeCompositor().use {
            val client = WaylandClient(it.address, it.address) {}
            val wayland = NativeLibrary.getInstance("libwayland-client.so.0")
            var timers = 0
            LibWayland.create(it.address, 0, LibWayland.coreInterface("callback"), 1, 0) // an object of the library: its event waits in the default queue
            wayland.getFunction("wl_display_roundtrip_queue").invokeInt(arrayOf(it.display, wayland.getFunction("wl_display_create_queue").invokePointer(arrayOf(it.display))))
            client.poll {
                if (wayland.getFunction("wl_display_prepare_read").invokeInt(arrayOf(it.display)) != 0) {
                    wayland.getFunction("wl_display_dispatch_pending").invokeInt(arrayOf(it.display))
                } else {
                    wayland.getFunction("wl_display_cancel_read").invokeVoid(arrayOf(it.display))
                    timers++
                }
            }
            assertEquals(1, timers)
            client.close()
        }
    }

    @Test
    fun `a pointer that goes is reported before the library hears of it`() {
        FakeCompositor("wl_seat").use {
            val events = ArrayList<String>()
            val client = WaylandClient(it.address, it.address) { present -> events += "pointer $present" }
            assertEquals(listOf("pointer false"), events)
            events.clear()
            it.poll()
            it.capabilities(3)
            client.poll { events += "poll" }
            assertEquals(listOf("poll", "poll", "pointer true"), events)
            events.clear()
            it.capabilities(2)
            client.poll { events += "poll" }
            assertEquals("pointer false", events.first())
            events.clear()
            it.capabilities(3)
            client.poll { events += "poll" }
            assertEquals(listOf("poll", "poll", "pointer true"), events)
            client.close()
        }
    }

    @Test
    fun `pointer loss read during the first poll clears the cursor before the second poll`() {
        FakeCompositor("wl_seat").use { compositor ->
            var shape = 0L
            val cursor = PointerCursor({}, { shape = it })
            WaylandClient(compositor.address, compositor.address, cursor::pointer).use { client ->
                compositor.poll()
                compositor.capabilities(3)
                client.poll {}
                cursor.shape = 7L
                var polls = 0
                client.poll {
                    if (polls++ == 0) {
                        compositor.capabilities(2)
                        compositor.poll()
                    } else {
                        assertFalse(cursor.present)
                        assertEquals(0L, shape)
                    }
                }
                assertEquals(2, polls)
            }
        }
    }

    @Test
    fun `losing and gaining the pointer in one read still releases and restores it`() {
        FakeCompositor("wl_seat").use { compositor ->
            val events = mutableListOf<Any>()
            val cursor = PointerCursor({ events += it }, { events += it })
            WaylandClient(compositor.address, compositor.address, cursor::pointer).use { client ->
                compositor.poll()
                compositor.capabilities(3)
                client.poll {}
                cursor.mode = CursorModes.DISABLED
                cursor.shape = 7L
                events.clear()
                compositor.capabilities(2)
                compositor.capabilities(3)
                compositor.poll()
                client.poll { events += "poll" }
                assertEquals(listOf<Any>(CursorModes.NORMAL, 0L, "poll", "poll", CursorModes.DISABLED, 7L), events)
            }
        }
    }

    @Test
    fun `without a seat at startup cursor requests wait for a pointer`() {
        FakeCompositor().use { compositor ->
            val events = mutableListOf<Any>()
            val cursor = PointerCursor({ events += it }, { events += it })
            WaylandClient(compositor.address, compositor.address, cursor::pointer).use { client ->
                assertFalse(cursor.present)
                assertTrue(events.isEmpty())
                cursor.mode = CursorModes.DISABLED
                cursor.shape = 7L
                assertTrue(events.isEmpty())
                compositor.offer("wl_seat")
                client.poll {}
                compositor.poll()
                compositor.capabilities(2)
                client.poll {}
                assertTrue(events.isEmpty())
                compositor.capabilities(3)
                client.poll {}
                assertEquals(listOf<Any>(CursorModes.DISABLED, 7L), events)
            }
        }
    }
}
