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

package org.libreblock.util.system.clipboard

import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertNull

@EnabledOnOs(OS.LINUX)
@Timeout(20)
class WaylandClipboardTest {
    private val c = NativeLibrary.getInstance("c")
    private val pipe = IntArray(2).also { assertEquals(0, c.getFunction("pipe").invokeInt(arrayOf(it))) }

    private fun close() = c.getFunction("close").invokeInt(arrayOf(pipe[1]))

    private fun write(text: String) {
        val bytes = text.toByteArray()
        val memory = Memory(bytes.size.toLong()).apply { write(0, bytes, 0, bytes.size) }
        var offset = 0L
        while (offset < bytes.size) {
            val count = c.getFunction("write").invoke(NativeLong::class.java, arrayOf(pipe[1], memory.share(offset), NativeLong(bytes.size - offset))) as NativeLong
            offset += count.toLong().also { check(it > 0) }
        }
    }

    @Test
    fun `a text longer than the pipe arrives whole`() {
        val text = "aä€\uD83D\uDE00".repeat(50_000)
        thread { write(text); close() }
        assertEquals(text, WaylandClipboard.read(pipe[0]))
    }

    @Test
    fun `without a pipe there is no text`() {
        assertNull(LibC.pipe(-1)) // the system refuses it
        assertNull(WaylandClipboard.receive(null) { error("asked") }.join())
    }

    @Test
    fun `the text comes through the pipe the owner was given`() {
        val pipe = checkNotNull(LibC.pipe())
        val text = WaylandClipboard.receive(pipe) { writer ->
            val memory = Memory(2).apply { write(0, "ab".toByteArray(), 0, 2) }
            c.getFunction("write").invoke(NativeLong::class.java, arrayOf(writer, memory, NativeLong(2)))
        }
        assertEquals("ab", text.join())
    }

    @Test
    fun `an owner that stops answering ends the reading`() {
        write("a")
        assertThrows<ClipboardTimeoutException> { WaylandClipboard.read(pipe[0], 50L) }
        close()
    }
}
