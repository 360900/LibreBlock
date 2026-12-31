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

package org.libreblock.gui.eros.window

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.crash.Restart
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.ClipboardOwner
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The process of the window on a desktop of its own, as the client starts it. */
@EnabledOnOs(OS.LINUX)
@Timeout(90)
abstract class ReportWindowTest {
    @TempDir
    lateinit var dir: File
    protected lateinit var display: WindowDesktop
    private val file get() = dir.resolve("reports/crash.txt")

    @BeforeEach
    fun start() {
        display = desktop()
        display.replaceClient(Started::class.java.name)
    }

    abstract fun desktop(): WindowDesktop

    @AfterEach
    fun stop() {
        if (::display.isInitialized) display.close()
    }

    private val restart get() = Restart(Long.MAX_VALUE, null, listOf("-Xmx64M", "-Dtest.option=a \\\"b"), listOf(dir.resolve("started").path) + ARGUMENTS)

    protected fun content(restart: Restart? = this.restart) =
        WindowContent("LibreBlock crashed while loading a world.", null, file.path, restart = restart, environment = mapOf("LIBGL_ALWAYS_SOFTWARE" to null))

    private fun open(content: WindowContent, report: String = DETAILS): Process {
        val variables = mapOf("LIBGL_ALWAYS_SOFTWARE" to "true", Restart.SCRIPT to dir.path)
        val window = display.child(ReportWindow::class.java.name, "${WindowProcess.LIMIT_MS}", variables = variables)
        content.write(window.outputStream, report)
        return window
    }

    protected fun <T> use(content: WindowContent = content(), report: String = DETAILS, action: (Process) -> T): T {
        val window = open(content, report)
        try {
            return action(window)
        } finally {
            window.destroyForcibly().waitFor()
        }
    }

    /** The lines of its output but the one of the library that draws no frame. */
    private fun said(window: Process) = window.inputStream.bufferedReader().lineSequence().filter { !it.startsWith("No plugins found") }

    /** The exit code of the window after [steps]. */
    protected fun close(vararg steps: String, content: WindowContent = content()): Int = use(content) { window ->
        display.user("wait", *steps)
        assertTrue(window.waitFor(20, TimeUnit.SECONDS), "still open after ${steps.toList()}")
        assertEquals(listOf("shown", "closed"), said(window).toList())
        window.exitValue()
    }

    @Test
    fun `exit closes, by enter, escape and the mouse`() {
        for (step in listOf("enter", "escape", "button:4")) assertEquals(0, close(step), step)
        assertFalse(dir.resolve("started").exists())
    }

    @Test
    fun `the details open, are copied and close again`() = use { window ->
        val (closed, open) = display.user("wait", "size", "back:5", "enter", "pause", "size").lines()
        assertNotEquals(closed, open)
        assertEquals("800x640", open)
        display.user("tab", "all", "copy", "pause")
        assertEquals(DETAILS, display.clipboard())
        assertEquals(closed, display.user("back:1", "enter", "pause", "size"))
        assertTrue(window.isAlive)
    }

    @Test
    fun `a drag right after a click selects from line to line`() = use {
        display.user("wait", "back:5", "enter", "pause", "drag", "copy", "pause")
        assertTrue('\n' in display.clipboard())
    }

    @Test
    fun `the button copies the report`() = use {
        display.user("wait", "button:0", "pause")
        assertEquals(DETAILS, display.clipboard())
    }

    @Test
    fun `the file and its folder open`() = use {
        display.user("wait", "button:1")
        assertEquals("${file.parent}|", display.opened()) // without the variable of the window
        display.user("back:3", "enter")
        assertEquals("${file.path}|", display.opened())
    }

    @Test
    fun `report copies the report and opens the page for a new issue without it`() = use { window ->
        display.user("wait", "button:2")
        assertEquals("https://github.com/360900/LibreBlock/issues/new|", display.opened())
        assertEquals(DETAILS, display.clipboard())
        assertTrue(window.isAlive)
    }

    @Test
    fun `restart waits for the end of the client, then starts it and closes`() {
        val client = display.child(Waiting::class.java.name)
        try {
            val restart = restart.copy(pid = client.pid(), started = Restart.started(client.pid()))
            use(content(restart)) { window ->
                display.user("wait", "button:3", "pause", "pause")
                assertTrue(window.isAlive)
                assertFalse(dir.resolve("started").exists())
                client.destroy()
                assertTrue(window.waitFor(20, TimeUnit.SECONDS))
                assertEquals(0, window.exitValue())
            }
            assertEquals("${ARGUMENTS.joinToString(";")}|a \\\"b|true|null", Started.read(dir.resolve("started")))
        } finally {
            client.destroyForcibly()
        }
    }

    @Test
    fun `restart of a bound window is left to the start script`() {
        assertEquals(0, close("button:3", content = content().copy(bound = true)))
        assertTrue(dir.resolve(Restart.REQUEST).exists())
        assertFalse(dir.resolve("started").exists())
    }

    @Test
    fun `the copied report survives exit`() = use { window ->
        display.user("wait", "button:0", "pause", "button:4", "gone")
        assertEquals(DETAILS, display.clipboard())
        assertTrue(window.isAlive)
    }

    @Test
    fun `the copied report survives restart`() = use {
        display.user("wait", "button:0", "pause", "button:3", "gone")
        Started.read(dir.resolve("started"))
        assertEquals(DETAILS, display.clipboard())
    }

    @Test
    fun `the copied report survives the exit of a bound window, and the start script knows`() = use(content().copy(bound = true)) { window ->
        display.user("wait", "button:0", "pause", "button:4", "gone")
        assertEquals("${window.pid()} ${Restart.started(window.pid())}", dir.resolve("clipboard").readText().trim())
        assertEquals(listOf("shown", "closed"), said(window).take(2).toList())
        assertEquals(DETAILS, display.clipboard())
    }

    @Test
    fun `exit works when the start script can not be told of the copied report`() {
        val content = content().copy(bound = true)
        dir.resolve("clipboard").mkdirs() // no file can be written there
        use(content) { window ->
            display.user("wait", "button:0", "pause", "button:4")
            assertTrue(window.waitFor(20, TimeUnit.SECONDS))
            assertEquals(0, window.exitValue())
            assertTrue("closed" in window.inputStream.bufferedReader().readLines())
        }
    }

    @Test
    fun `without a window the process ends once another program takes the clipboard`() = take("take")

    protected fun take(step: String) = use { window ->
        display.user("wait", "button:0", "pause", "button:4", "gone")
        assertFalse(window.waitFor(1, TimeUnit.SECONDS))
        display.user(step)
        assertTrue(window.waitFor(1, TimeUnit.SECONDS))
        assertEquals(0, window.exitValue())
    }

    @Test
    fun `a long report is copied whole`() {
        val report = "0123456789 abcdef\n".repeat(20_000)
        use(report = report) {
            display.user("wait", "button:0", "pause")
            assertEquals(report, display.clipboard())
        }
    }

    object Waiting {
        @JvmStatic
        fun main(arguments: Array<String>) = Thread.sleep(60_000)
    }

    /** The client started again: writes down how it was started. */
    object Started {
        @JvmStatic
        fun main(arguments: Array<String>) {
            Restart.begin(arguments.toList())
            check(!File(System.getenv(Restart.FILE)).exists())
            val part = File(arguments[0] + ".part")
            part.writeText("${arguments.drop(1).joinToString(";")}|${System.getProperty("test.option")}|${System.getenv(Restart.RESTARTED)}|${System.getenv("LIBGL_ALWAYS_SOFTWARE")}")
            part.renameTo(File(arguments[0]))
        }

        fun read(file: File): String {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            while (!file.exists()) {
                check(System.nanoTime() < end) { "nothing was started" }
                Thread.sleep(20)
            }
            return file.readText()
        }
    }

    companion object {
        /** All that is special in a file with arguments. */
        private val ARGUMENTS = listOf("a b", "", "@c", "#d", "'e", "\"f\\", "g\nh\ti", "ü")
        val DETAILS = (1..200).joinToString("\n") { "\tat line $it ä" }
    }
}

class SwingReportWindowTest : ReportWindowTest() {
    override fun desktop(): WindowDesktop {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        return WindowDisplay(dir)
    }

    @Test
    fun `another program that never says what it copied takes the clipboard too`() = take("take:silent")

    /** The text of the program before is not to be had. */
    private class Refusing(private val set: () -> Unit) : Clipboard("test") {
        override fun setContents(contents: Transferable, owner: ClipboardOwner?) = set()
        override fun getContents(requestor: Any?): Transferable? = Thread.sleep(60_000).let { null }
        override fun getData(flavor: DataFlavor): Any? = getContents(null)
    }

    @Test
    fun `a copy only counts once the text can be read back, in time`() {
        val types = arrayOf(Clipboard::class.java, StringSelection::class.java, Function0::class.java)
        val method = SwingReportWindow::class.java.getDeclaredMethod("put", *types).apply { isAccessible = true }
        fun put(clipboard: Clipboard) = try {
            method.invoke(SwingReportWindow, clipboard, StringSelection("report"), {})
        } catch (error: InvocationTargetException) {
            throw error.targetException
        }

        fun failure(set: () -> Unit): String? {
            val start = System.nanoTime()
            val error = assertFailsWith<IllegalStateException> { put(Refusing(set)) }
            assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5))
            return error.message
        }
        assertEquals("the clipboard does not answer", failure { Thread.sleep(60_000) }) // the X server hangs
        assertEquals("the clipboard does not answer", failure {}) // the program that still has it hangs
        put(Clipboard("test"))
        assertEquals("it is locked", failure { throw IllegalStateException("it is locked") })
    }
}

class GlfwReportWindowTest : ReportWindowTest() {
    override fun desktop() = compositor()

    private fun compositor(): WindowCompositor {
        assumeTrue(WindowCompositor.available, "The libraries of Wayland are needed")
        return WindowCompositor(dir)
    }

    /** A window that has [limit] milliseconds and is sent to an X server that takes connections but never answers. */
    private fun hanging(limit: Long, action: (Process) -> Unit) = ServerSocket().use { server ->
        val number = (100..200).first { runCatching { server.bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 6000 + it)) }.isSuccess }
        val window = display.child(ReportWindow::class.java.name, "$limit", variables = mapOf("DISPLAY" to "127.0.0.1:$number"))
        try {
            content().write(window.outputStream, DETAILS)
            action(window)
        } finally {
            window.descendants().forEach(ProcessHandle::destroyForcibly)
            window.destroyForcibly()
        }
    }

    @Test
    fun `an X server that does not answer leaves the window to Wayland, which may be slow too`() {
        (display as WindowCompositor).delay = 4000
        val start = System.nanoTime()
        hanging(WindowProcess.LIMIT_MS) { window ->
            val opened = WindowProcess.Opened(window, start + WindowProcess.LIMIT_MS * 1_000_000L, follows = true) // as the client
            assertTrue(opened.shown())
            assertTrue(System.nanoTime() - start > TimeUnit.SECONDS.toNanos(9))
            display.user("wait", "enter", "gone")
            opened.closed()
            assertEquals(0, window.waitFor())
        }
    }

    @Test
    fun `nothing is left when neither X nor Wayland answers in time`() {
        (display as WindowCompositor).delay = 60_000
        hanging(9000) { window ->
            Thread.sleep(8000)
            val processes = window.descendants().toList()
            assertEquals(1, processes.size)
            val output = window.inputStream.bufferedReader().readText()
            assertTrue(window.waitFor(1, TimeUnit.SECONDS))
            assertEquals(WindowProcess.FAILED, window.exitValue(), output)
            assertTrue("The window does not come" in output, output)
            assertFalse("shown" in output.lines(), output)
            for (process in processes) process.onExit().get(3, TimeUnit.SECONDS)
        }
    }

    @Test
    fun `a window without its input ends in time`() {
        val window = display.child(ReportWindow::class.java.name, "1000")
        try {
            assertTrue(window.waitFor(10, TimeUnit.SECONDS))
            assertEquals(WindowProcess.FAILED, window.exitValue())
        } finally {
            window.destroyForcibly()
        }
    }

    @Test
    fun `a first picture the compositor does not take is no window`() {
        for (answer in listOf(WindowCompositor.Answers.ERROR, WindowCompositor.Answers.NONE)) {
            (display as WindowCompositor).answers = answer
            use { window ->
                val output = window.inputStream.bufferedReader().readText()
                assertEquals(WindowProcess.FAILED, window.waitFor(), output)
                assertFalse("shown" in output.lines(), output)
            }
        }
    }

    @Test
    fun `the window ends with its compositor, and the client hears it`() = use(content().copy(bound = true)) { window ->
        val opened = WindowProcess.Opened(window, System.nanoTime() + WindowProcess.LIMIT_MS * 1_000_000L, follows = true)
        display.user("wait")
        assertTrue(opened.shown())
        (display as WindowCompositor).end()
        assertTrue(window.waitFor(10, TimeUnit.SECONDS))
        assertEquals(0, window.exitValue())
        opened.closed()
    }

    /** The copy waits for its text meanwhile, so the keys after it are still queued. */
    @Test
    fun `nothing the user did is handled once the compositor is gone`(): Unit = use { window ->
        val display = display as WindowCompositor
        display.user("wait")
        display.pastes = false
        display.user("back:4", "enter", "tab", "enter") // copy, then open the folder
        display.end()
        assertTrue(window.waitFor(10, TimeUnit.SECONDS))
        assertEquals(0, window.exitValue())
        assertFailsWith<IllegalStateException> { display.opened(1) }
    }

    @Test
    fun `a closed window with a copied report ends with its compositor`() = use { window ->
        display.user("wait", "button:0", "pause", "button:4", "gone")
        assertFalse(window.waitFor(1, TimeUnit.SECONDS))
        (display as WindowCompositor).end()
        assertTrue(window.waitFor(10, TimeUnit.SECONDS))
    }

    @Test
    fun `a keyboard without a keymap does no harm`() {
        (display as WindowCompositor).layout = null
        assertEquals(0, close("button:0", "pause", "button:4", "take"))
    }

    @Test
    fun `a window without a picture never counts as shown`() {
        (display as WindowCompositor).memory = false
        use { window ->
            val output = window.inputStream.bufferedReader().readText()
            assertEquals(WindowProcess.FAILED, window.waitFor(), output)
            assertTrue("The compositor takes no pictures from memory" in output, output)
            assertFalse("shown" in output.lines(), output)
        }
    }
}
