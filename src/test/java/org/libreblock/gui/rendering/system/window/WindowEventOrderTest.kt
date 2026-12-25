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


package org.libreblock.gui.rendering.system.window

import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import kotlin.test.assertEquals

/** Window events reach their consumers in arrival order (ui/controls 4). */
class WindowEventOrderTest {

    @Test
    fun `events of the window thread are dispatched at once`() {
        val seen = ArrayList<String>()
        val order = WindowEventOrder<String> { seen += it; true }
        assertEquals(true, order.fire("key t"))
        assertEquals(listOf("key t"), seen)
    }

    @Test
    fun `event of another thread waits for the window thread and is not overtaken`() {
        val seen = ArrayList<String>()
        val order = WindowEventOrder<String> { seen += it; false }
        Thread { order.defer("key h"); order.defer("char h") }.apply { start(); join() }
        assertEquals(emptyList(), seen)

        order.fire("key i")
        order.fire("char i")
        assertEquals(listOf("key h", "char h", "key i", "char i"), seen)
    }

    @Test
    fun `an event that is not ready holds the later ones back`() {
        val seen = ArrayList<String>()
        var ready = false
        var prepared = 0
        val order = WindowEventOrder<String>({ event -> if (event == "paste") { prepared++; { ready } } else null }) { seen += it; true }
        order.fire("control")
        assertEquals(false, order.fire("paste"))
        order.fire("char a")
        order.flush()
        assertEquals(listOf("control"), seen)
        assertEquals(true, order.pass("close"))

        ready = true
        order.flush()
        assertEquals(listOf("control", "close", "paste", "char a"), seen)
        assertEquals(1, prepared)
        assertEquals(true, order.fire("char b"))
    }

    @Test
    fun `flush dispatches what waits, once`() {
        val seen = ArrayList<String>()
        val order = WindowEventOrder<String> { seen += it; false }
        order.defer("key a")
        order.flush()
        order.flush()
        assertEquals(listOf("key a"), seen)
    }

    @Test
    fun `events of many threads keep each thread's order`() {
        val seen = ArrayList<Pair<Int, Int>>()
        val order = WindowEventOrder<Pair<Int, Int>> { seen += it; false }
        val start = CountDownLatch(1)
        val threads = (0 until 8).map { thread -> Thread { start.await(); for (index in 0 until 1000) order.defer(Pair(thread, index)) } }
        threads.forEach(Thread::start)
        start.countDown()
        while (threads.any { it.isAlive }) order.flush()
        order.flush()

        assertEquals(8000, seen.size)
        for (thread in 0 until 8) assertEquals((0 until 1000).toList(), seen.filter { it.first == thread }.map { it.second })
    }
}
