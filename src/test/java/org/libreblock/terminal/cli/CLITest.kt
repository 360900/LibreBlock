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

package org.libreblock.terminal.cli

import org.jline.reader.EndOfFileException
import org.jline.reader.LineReader
import org.jline.reader.LineReaderBuilder
import org.jline.terminal.Terminal
import org.jline.terminal.TerminalBuilder
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.libreblock.gui.eros.crash.CrashReportState
import java.io.IOError
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CLITest {

    /** How often the input is asked for when each try fails with [error]. */
    private fun reads(error: Throwable): Int {
        var reads = 0
        val reader = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(LineReader::class.java)) { _, method, _ ->
            check(method.name == "readLine")
            if (++reads > 100) throw EndOfFileException()
            throw error
        } as LineReader
        CLI::class.java.getDeclaredMethod("pollLines", LineReader::class.java).apply { isAccessible = true }.invoke(CLI, reader)
        return reads
    }

    @Test
    @Timeout(10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    fun `a terminal that can not be read ends the input`() {
        assertEquals(1, reads(IOError(IOException("Input/output error"))))
    }

    @Test
    fun `a closed terminal ends the input`() { // it is as soon as the process begins to end, which may take as long as the crash window is open
        assertEquals(1, reads(IllegalStateException("Terminal has been closed")))
    }

    @Test
    fun `any other error of the reader does not end the input`() {
        assertEquals(101, reads(IllegalStateException("something else")))
    }

    @Test
    fun `a crash stops the CLI from reading more commands`() {
        val crashed = CrashReportState::class.java.getDeclaredField("crashed").apply { isAccessible = true }
        val previous = CrashReportState.crashed
        try {
            crashed.setBoolean(null, true)
            assertEquals(0, reads(EndOfFileException()))
        } finally {
            crashed.setBoolean(null, previous)
        }
    }

    @Test
    fun `a crash closes the terminal from outside the CLI thread`() {
        val closes = AtomicInteger()
        val terminal = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Terminal::class.java)) { _, method, _ ->
            check(method.name == "close")
            closes.incrementAndGet()
            null
        } as Terminal
        val field = CLI::class.java.getDeclaredField("activeTerminal").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val active = field.get(null) as AtomicReference<Terminal>
        val previous = active.getAndSet(terminal)
        try {
            CLI.closeForCrash()
            CLI.closeForCrash()
            assertEquals(1, closes.get())
        } finally {
            active.set(previous)
        }
    }

    @Test
    fun `a terminal that closes during a call is closed too`() {
        val error = IllegalStateException("Already closed") // of the memory for the call
        assertTrue(CLI.closed(error, ending = true))
        assertFalse(CLI.closed(error, ending = false))
        assertFalse(CLI.closed(IOException(), ending = true))
    }

    @Test
    @Timeout(20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    fun `the terminal of the library ends the input once it is closed`() {
        val terminal = TerminalBuilder.builder().system(false).streams(InputStream.nullInputStream(), OutputStream.nullOutputStream()).build()
        val reader = LineReaderBuilder.builder().terminal(terminal).build()
        terminal.close()
        val error = assertFailsWith<IllegalStateException> { reader.readLine() }
        assertEquals(1, reads(error))
    }
}
