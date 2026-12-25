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
import com.sun.jna.Pointer
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.util.system.DesktopAPI
import org.lwjgl.glfw.GLFW.GLFW_PLATFORM
import org.lwjgl.glfw.GLFW.GLFW_PLATFORM_X11
import org.lwjgl.glfw.GLFW.glfwInit
import org.lwjgl.glfw.GLFW.glfwInitHint
import org.lwjgl.glfw.GLFW.glfwTerminate
import org.lwjgl.glfw.GLFW.glfwWaitEventsTimeout
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.system.exitProcess
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** On an X server of its own, which has no other clients. */
@EnabledOnOs(OS.LINUX)
@Timeout(60)
class X11ClipboardTest {

    /** Another program that has the clipboard: [answers] by target, in parts of [part] bytes if they are longer; none of them if [silent]. */
    private class Owner(private val answers: Map<String, ByteArray>, private val part: Int = Int.MAX_VALUE, private val silent: Boolean = false) : AutoCloseable {
        private val x = NativeLibrary.getInstance("libX11.so.6")
        private val connection = checkNotNull(x.getFunction("XOpenDisplay").invokePointer(arrayOf(display))) { "Can not connect to $display" }
        private val window = long("XCreateSimpleWindow", connection, long("XDefaultRootWindow", connection), 0, 0, 1, 1, 0, NativeLong(0), NativeLong(0))
        private val clipboard = atom("CLIPBOARD")
        private val event = Memory(EVENT_SIZE)
        private var parts = ArrayDeque<ByteArray>()
        private var target = NativeLong(0)
        @Volatile private var closed = false
        @Volatile var written = 0
            private set
        private val worker: Thread

        init {
            call("XSetSelectionOwner", connection, clipboard, window, NativeLong(0))
            call("XSync", connection, 0)
            worker = thread(name = "Clipboard owner") {
                while (!closed) {
                    if (call("XPending", connection) == 0) {
                        Thread.sleep(1)
                        continue
                    }
                    call("XNextEvent", connection, event)
                    if (!silent) handle()
                }
            }
        }

        private fun call(name: String, vararg arguments: Any?) = x.getFunction(name).invokeInt(arguments)
        private fun long(name: String, vararg arguments: Any?) = x.getFunction(name).invoke(NativeLong::class.java, arguments) as NativeLong
        private fun atom(name: String) = long("XInternAtom", connection, name, 0)
        private fun field(index: Int) = event.getNativeLong(index * 8L)

        private fun write(window: NativeLong, property: NativeLong, type: NativeLong, format: Int, data: Pointer, count: Int) {
            call("XChangeProperty", connection, window, property, type, format, 0, data, count)
        }

        private fun write(window: NativeLong, property: NativeLong, bytes: ByteArray) {
            write(window, property, target, 8, Memory(bytes.size + 1L).apply { write(0, bytes, 0, bytes.size) }, bytes.size)
            written++
        }

        private fun handle() {
            when (event.getInt(0)) {
                SELECTION_REQUEST -> answer(field(5), field(7), field(8))
                PROPERTY_NOTIFY -> if (event.getInt(7 * 8L) == DELETED) parts.removeFirstOrNull()?.let { write(field(4), field(5), it) }
            }
            call("XFlush", connection)
        }

        private fun answer(requestor: NativeLong, target: NativeLong, property: NativeLong) {
            this.target = target
            val answer = answers.entries.find { atom(it.key) == target }?.value
            if (answer != null && answer.size > part) {
                call("XSelectInput", connection, requestor, NativeLong(PROPERTY_CHANGE_MASK))
                parts += answer.toList().chunked(part) { it.toByteArray() } + ByteArray(0)
                write(requestor, property, atom("INCR"), 32, Memory(8).apply { setLong(0, answer.size.toLong()) }, 1)
            } else if (answer != null) {
                write(requestor, property, answer)
            }
            val notify = Memory(EVENT_SIZE).apply { clear() }
            notify.setInt(0, SELECTION_NOTIFY)
            for ((index, value) in listOf(requestor, clipboard, target, if (answer == null) NativeLong(0) else property).withIndex()) notify.setNativeLong((4 + index) * 8L, value)
            call("XSendEvent", connection, requestor, 0, NativeLong(0), notify)
        }

        override fun close() {
            closed = true
            worker.join()
            call("XCloseDisplay", connection)
        }
    }

    private fun utf8(text: String) = mapOf("UTF8_STRING" to text.toByteArray())

    @Test
    fun `the clipboard without an owner is empty`() {
        assertNull(X11Clipboard.read(display))
    }

    @Test
    fun `text of another program`() {
        Owner(utf8(TEXT)).use { assertEquals(TEXT, X11Clipboard.read(display)) }
        Owner(utf8("")).use { assertEquals("", X11Clipboard.read(display)) }
        assertNull(X11Clipboard.read(display))
    }

    @Test
    fun `an owner that only knows the old text type or none`() {
        Owner(mapOf("STRING" to "aä".toByteArray(Charsets.ISO_8859_1))).use { assertEquals("aä", X11Clipboard.read(display)) }
        Owner(mapOf("image/png" to ByteArray(4))).use { assertNull(X11Clipboard.read(display)) }
    }

    @Test
    fun `an owner that never answers ends the reading`() {
        Owner(emptyMap(), silent = true).use {
            val start = System.nanoTime()
            assertThrows<ClipboardTimeoutException> { X11Clipboard.read(display, 200L) }
            assert(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5))
        }
    }

    @Test
    fun `a megabyte arrives whole, at once and in parts`() {
        val text = TEXT.repeat((1 shl 20) / TEXT.toByteArray().size + 1)
        Owner(utf8(text)).use {
            assertEquals(text, X11Clipboard.read(display))
            assertEquals(1, it.written)
        }
        Owner(utf8(text), part = 65_535).use { // splits characters
            assertEquals(text, X11Clipboard.read(display))
            assertEquals(text.toByteArray().size / 65_535 + 2, it.written)
        }
    }

    @Test
    fun `the client reads its own text, and so do others`() {
        val command = listOf(File(System.getProperty("java.home"), "bin/java").path, "-Xmx256M", "-cp", System.getProperty("java.class.path"), Client::class.java.name)
        val client = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).apply { environment() += "DISPLAY" to display; environment() -= "WAYLAND_DISPLAY" }.start()
        try {
            val lines = client.inputStream.bufferedReader()
            assertEquals("own text", generateSequence(lines::readLine).firstOrNull { it.startsWith("own") })
            assertEquals(TEXT, X11Clipboard.read(display))
            client.outputStream.close()
            assertEquals(0, client.waitFor())
        } finally {
            client.destroyForcibly()
        }
    }

    /** Copies like the game with a window does, and answers others until its input ends. */
    object Client {
        @JvmStatic
        fun main(args: Array<String>) {
            glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_X11)
            check(glfwInit())
            val desktop = DesktopAPI()
            desktop.setClipboard(TEXT)
            val own = desktop.requestClipboard()
            while (!own.isDone) glfwWaitEventsTimeout(0.01)
            println(if (own.get() == TEXT) "own text" else "own text is wrong: ${own.get()}")
            val input = thread(isDaemon = true) { while (System.`in`.read() >= 0) Unit }
            while (input.isAlive) glfwWaitEventsTimeout(0.01)
            glfwTerminate()
            exitProcess(0)
        }
    }

    companion object {
        private const val TEXT = "aä€\uD83D\uDE00\n"
        private const val EVENT_SIZE = 24L * 8L
        private const val PROPERTY_CHANGE_MASK = 1L shl 22
        private const val PROPERTY_NOTIFY = 28
        private const val SELECTION_REQUEST = 30
        private const val SELECTION_NOTIFY = 31
        private const val DELETED = 1

        private var server: Process? = null
        private var display = ""

        @JvmStatic
        @BeforeAll
        fun start() {
            val program = System.getenv("PATH").orEmpty().split(File.pathSeparator).map { File(it, "Xvfb") }.find { it.canExecute() }
            assumeTrue(program != null, "Xvfb is needed")
            // it picks a free display and prints its number once it listens; a reset after its last client would refuse the next one
            val server = ProcessBuilder(program!!.path, "-displayfd", "1", "-screen", "0", "640x480x24", "-nolisten", "tcp", "-noreset").redirectError(ProcessBuilder.Redirect.DISCARD).start()
            this.server = server
            val number = CompletableFuture.supplyAsync { server.inputStream.bufferedReader().readLine() }.completeOnTimeout(null, 20, TimeUnit.SECONDS).get()
            if (number == null) stop()
            assumeTrue(number != null, "Xvfb did not start")
            display = ":$number"
        }

        @JvmStatic
        @AfterAll
        fun stop() {
            val server = server ?: return
            server.destroy()
            if (!server.waitFor(10, TimeUnit.SECONDS)) server.destroyForcibly()
        }
    }
}
