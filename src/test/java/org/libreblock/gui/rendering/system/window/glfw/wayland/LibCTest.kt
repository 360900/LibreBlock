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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import sun.misc.Signal
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@EnabledOnOs(OS.LINUX)
@Timeout(20)
class LibCTest {
    private val c = NativeLibrary.getInstance("c")

    /** How long a poll of [limit] milliseconds took and whether it found data, while signals come all the time and [action] runs with the writing end. */
    private fun poll(limit: Int, action: (Int) -> Unit = {}): Pair<Long, Boolean> {
        val signal = Signal("WINCH")
        val before = Signal.handle(signal) {}
        val (reader, writer) = LibC.pipe()!!
        try {
            val id = CompletableFuture<Int>()
            val result = CompletableFuture<Pair<Long, Boolean>>()
            Thread {
                id.complete(c.getFunction("gettid").invokeInt(emptyArray()))
                val start = System.nanoTime()
                val found = LibC.poll(reader, limit) != 0
                result.complete(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) to found)
            }.start()
            val process = ProcessHandle.current().pid().toInt()
            repeat(5) {
                Thread.sleep(50)
                if (!result.isDone) assertEquals(0, c.getFunction("tgkill").invokeInt(arrayOf(process, id.join(), signal.number)))
            }
            action(writer)
            return result.get(10, TimeUnit.SECONDS)
        } finally {
            LibC.close(reader)
            LibC.close(writer)
            Signal.handle(signal, before)
        }
    }

    @Test
    fun `a signal does not end the wait`() {
        val (time, found) = poll(800)
        assertTrue(!found && time in 790..5000, "$time $found")
    }

    @Test
    fun `data that comes after a signal is found`() {
        val (time, found) = poll(8000) { writer -> c.getFunction("write").invokeInt(arrayOf(writer, "x".toByteArray(), 1L)) }
        assertTrue(found && time < 7000, "$time $found")
    }
}
