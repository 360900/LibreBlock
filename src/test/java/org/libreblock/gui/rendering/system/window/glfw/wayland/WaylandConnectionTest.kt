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
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.glfw.PointerCursor
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland.uint
import org.libreblock.util.system.clipboard.WaylandClipboard
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@EnabledOnOs(OS.LINUX)
@Timeout(20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD) // a wait without an end would hang the run
class WaylandConnectionTest {
    private val wayland by lazy { NativeLibrary.getInstance("libwayland-client.so.0") }
    private val FakeCompositor.address get() = Pointer.nativeValue(display)

    @AfterEach
    fun reset() {
        WaylandClipboard.lost = false
    }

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
            val client = WaylandClient(it.address, it.address, {})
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
            val client = WaylandClient(it.address, it.address, {})
            var timers = 0
            it.libraryEvent()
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

    /** Event for the library read, then the end: GLFW asks such a connection for ever. */
    private fun FakeCompositor.endWithEvent() {
        libraryEvent()
        end()
    }

    /** An object of the library: its event waits in the default queue, those for others in theirs. */
    private fun FakeCompositor.libraryEvent() {
        LibWayland.create(address, 0, LibWayland.coreInterface("callback"), 1, 0)
        val queue = wayland.getFunction("wl_display_create_queue").invokePointer(arrayOf(display))
        try {
            wayland.getFunction("wl_display_roundtrip_queue").invokeInt(arrayOf(display, queue))
        } finally {
            wayland.getFunction("wl_event_queue_destroy").invokeVoid(arrayOf(queue))
        }
    }

    /** The highest id of [IDS] new objects: more than were freed, whose ids come first. */
    private fun FakeCompositor.nextId(): Int {
        val proxies = List(IDS) { LibWayland.create(address, 0, LibWayland.coreInterface("callback"), 1, 0) }
        return proxies.maxOf { wayland.getFunction("wl_proxy_get_id").invokeInt(arrayOf(Pointer(it))) }.also { proxies.forEach(LibWayland::destroy) }
    }

    @Test
    fun `the library is not asked for events once the compositor is gone`() {
        FakeCompositor().use {
            val client = WaylandClient(it.address, it.address, {})
            it.endWithEvent()
            var polls = 0
            repeat(2) { client.poll { polls++ } }
            assertTrue(client.lost)
            assertEquals(0, polls)
            client.close()
        }
    }

    @Test
    fun `a compositor that goes during the first poll gets no second one`() {
        FakeCompositor().use {
            val client = WaylandClient(it.address, it.address, {})
            var polls = 0
            client.poll {
                polls++
                it.endWithEvent()
                it.poll() // the library notices the end
            }
            assertTrue(client.lost)
            assertEquals(1, polls)
            client.close()
        }
    }

    @Test
    fun `a loss behind queued events and unread data is noticed before the library is asked`() {
        FakeCompositor("wl_seat").use {
            val client = WaylandClient(it.address, it.address, {})
            it.offer("wl_output")
            it.libraryEvent() // reads the offer into our queue, too
            it.offer("wl_data_device_manager")
            it.end()
            var polls = 0
            client.poll { polls++ }
            assertTrue(client.lost)
            assertEquals(0, polls)
            assertNull(WaylandClipboard.current) // the last data opens nothing
            client.close()
        }
    }

    @Test
    fun `a loss that the first poll misses ends before the second one`() {
        FakeCompositor().use {
            val client = WaylandClient(it.address, it.address, {})
            var polls = 0
            client.poll {
                polls++
                it.libraryEvent()
                it.end()
            }
            assertTrue(client.lost)
            assertEquals(1, polls)
            client.close()
        }
    }

    @Test
    fun `nothing is asked of a compositor that is gone`() {
        FakeCompositor("wl_compositor", "wl_seat", "wl_data_device_manager").use {
            val library = WaylandConnection(it.address)
            val surface = library.create(library.bind("wl_compositor", 1), 0, "surface", 1, 0)
            val client = WaylandClient(it.address, surface, {})
            val clipboard = assertNotNull(WaylandClipboard.current)
            client.frame(1, 60)
            assertFalse(WaylandClipboard.lost)
            it.end()
            client.poll {}
            assertTrue(WaylandClipboard.lost)

            val id = it.nextId()
            client.shown() // the next frame would ask again
            client.frame(1, 60)
            assertNull(clipboard.request().join())
            client.close()
            assertTrue(it.nextId() <= id + IDS)
            assertNull(WaylandClipboard.current)
            library.close()
        }
    }

    @Test
    fun `a frame that notices the loss asks for no callback`() {
        FakeCompositor("wl_compositor").use {
            val library = WaylandConnection(it.address)
            val surface = library.create(library.bind("wl_compositor", 1), 0, "surface", 1, 0)
            val client = WaylandClient(it.address, surface, {})
            client.frame(1, 60)
            it.end()
            val id = it.nextId()
            client.shown()
            client.frame(1, 60)
            assertTrue(client.lost)
            assertTrue(it.nextId() <= id + IDS)
            client.close()
            library.close()
        }
    }

    @Test
    fun `a pointer that goes is reported before the library hears of it`() {
        FakeCompositor("wl_seat").use {
            val events = ArrayList<String>()
            val client = WaylandClient(it.address, it.address, { present -> events += "pointer $present" })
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
    fun `a keyboard that goes is reported before the library hears of it`() {
        FakeCompositor("wl_seat").use {
            val events = ArrayList<String>()
            val client = WaylandClient(it.address, it.address, {}, { present -> events += "keyboard $present" })
            assertEquals(listOf("keyboard false"), events)
            events.clear()
            it.poll()
            it.capabilities(2)
            client.poll { events += "poll" }
            assertEquals(listOf("poll", "poll", "keyboard true"), events)
            events.clear()
            it.capabilities(0)
            client.poll { events += "poll" }
            assertEquals("keyboard false", events.first())
            events.clear()
            it.capabilities(2)
            client.poll { events += "poll" }
            assertEquals(listOf("poll", "poll", "keyboard true"), events)
            client.close()
        }
    }

    /** The keyboard that the client asked for last, once the compositor has read that. */
    private fun FakeCompositor.keyboard(): Int {
        poll()
        return requests.last { it[0] == objects["wl_seat"] && it[1] == 1 }[2]
    }

    private fun WaylandClient.follow(compositor: FakeCompositor) = repeat(5) {
        poll {}
        compositor.poll()
    }

    /** The library ends the process when it is asked for the name of a key without a keymap. */
    @Test
    fun `keys have names once the library has its keymap, not with the one of the client`() {
        FakeCompositor("wl_seat").use {
            val client = WaylandClient(it.address, it.address, {})
            client.follow(it)
            assertFalse(client.named) // no keyboard
            it.capabilities(3)
            client.follow(it)
            assertFalse(client.named) // no keymap
            it.keymap(it.keyboard(), format = 0)
            it.keymap(it.keyboard(), size = 0)
            client.follow(it)
            assertFalse(client.named)

            it.keymap(it.keyboard())
            val names = ArrayList<Boolean>()
            client.poll { names += client.named }
            assertEquals(listOf(false, false), names)
            client.follow(it)
            assertTrue(client.named)

            it.capabilities(1)
            client.follow(it)
            assertTrue(client.named) // the library keeps it
            client.close()
        }
    }

    /** While the client waits for a frame it handles its own events, but not those of the library. */
    @Test
    fun `keys have no names yet when the library is behind with a new seat`() {
        FakeCompositor("wl_compositor").use {
            it.plugged = true
            var keymap = false
            val library = WaylandConnection(it.address)
            library.changed = {
                val seat = library.bind("wl_seat", 1)
                if (seat != 0L) library.listen(seat) { event, _ ->
                    if (event == 0) library.listen(library.create(seat, 1, "keyboard", 1, 0)) { type, arguments ->
                        if (type == 0) {
                            LibC.close(arguments.uint(1))
                            keymap = true
                        }
                    }
                }
            }
            val surface = library.create(library.bind("wl_compositor", 1), 0, "surface", 1, 0)
            val client = WaylandClient(it.address, surface, {})
            client.frame(1, 60)
            it.offer("wl_seat")
            repeat(5) { client.frame(1, 60) }
            assertEquals(1, it.requests.count { request -> request[0] == it.objects["wl_seat"] && request[1] == 1 })
            var polls = 0
            while (!client.named) {
                assertTrue(polls++ < 1000)
                client.poll {
                    library.dispatch()
                    library.flush()
                }
                assertTrue(keymap || !client.named)
                Thread.sleep(2)
            }
            client.close()
            library.close()
        }
    }

    @Test
    fun `a keyboard that goes before the library has its keymap does not count`() {
        FakeCompositor("wl_seat").use {
            val client = WaylandClient(it.address, it.address, {})
            client.follow(it)
            it.capabilities(3)
            client.follow(it)
            it.keymap(it.keyboard())
            it.running = false // no answer
            repeat(5) { client.poll {} }
            assertFalse(client.named)
            it.capabilities(1)
            client.poll {}
            it.running = true
            client.follow(it)
            assertFalse(client.named)
            it.capabilities(3)
            client.follow(it)
            assertFalse(client.named)
            it.keymap(it.keyboard())
            client.follow(it)
            assertTrue(client.named)
            client.close()
        }
    }

    @Test
    fun `losing and gaining the keyboard in one read still releases and restores it`() {
        FakeCompositor("wl_seat").use { compositor ->
            val events = ArrayList<String>()
            WaylandClient(compositor.address, compositor.address, {}, { present -> events += "keyboard $present" }).use { client ->
                compositor.poll()
                compositor.capabilities(2)
                client.poll {}
                events.clear()
                compositor.capabilities(0)
                compositor.capabilities(2)
                compositor.poll()
                client.poll { events += "poll" }
                assertEquals(listOf("keyboard false", "poll", "poll", "keyboard true"), events)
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

    private companion object {
        const val IDS = 16
    }
}
