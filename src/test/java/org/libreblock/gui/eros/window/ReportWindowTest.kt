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
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.crash.Restart
import org.libreblock.util.crash.ReportNames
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
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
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
    protected val windowErrors get() = dir.resolve("window.err")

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

    protected val restart get() = Restart(Long.MAX_VALUE, null, listOf("-Xmx64M", "-Dtest.option=a \\\"b"), listOf(dir.resolve("started").path) + ARGUMENTS)

    protected fun content(restart: Restart? = this.restart) =
        WindowContent("LibreBlock crashed while loading a world.", null, file.path, restart = restart, environment = mapOf("LIBGL_ALWAYS_SOFTWARE" to null))

    private fun open(content: WindowContent, report: String, limit: Long, merged: Boolean): Process {
        val variables = mapOf("LIBGL_ALWAYS_SOFTWARE" to "true", Restart.SCRIPT to dir.path)
        // The client reads the window's stdout as a protocol, warnings of the VM are not part of it
        val window = display.child(ReportWindow::class.java.name, "$limit", variables = variables, errorFile = if (merged) null else windowErrors)
        content.write(window.outputStream, report)
        return window
    }

    protected fun <T> use(content: WindowContent = content(), report: String = DETAILS, limit: Long = WindowProcess.LIMIT_MS, merged: Boolean = false, action: (Process) -> T): T {
        val window = open(content, report, limit, merged)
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
        assertTrue(window.waitFor(20, TimeUnit.SECONDS), "still open after ${steps.toList()}: ${windowErrors.readText()}")
        assertEquals(listOf("shown", "closed"), said(window).toList(), windowErrors.readText())
        window.exitValue()
    }

    @Test
    fun `exit closes, by escape, the mouse and the keyboard`() {
        for (steps in listOf(arrayOf("escape"), arrayOf("button:4"), arrayOf("back:1", "enter"))) assertEquals(0, close(*steps), steps.toList().toString())
        assertFalse(dir.resolve("started").exists())
    }

    @Test
    fun `enter does nothing until the user goes to a button`() = use { window ->
        val size = display.user("wait", "enter", "enter", "pause", "size")
        assertTrue(window.isAlive)
        assertNotEquals(size, display.user("tab", "tab", "enter", "pause", "size")) // the details
        assertTrue(window.isAlive)
    }

    /** The files of the font in the temporary folder. */
    private fun fonts(temporary: File) = temporary.list().orEmpty().filter { it.startsWith("libreblock-font") }

    /** A window with only the fonts in [folder], and with [temporary] for its files. */
    private fun fontless(temporary: File, folder: String = "/nonexistent", limit: Long = WindowProcess.LIMIT_MS): Process {
        val fonts = dir.resolve("fonts.conf").apply { writeText("<fontconfig><dir>$folder</dir><cachedir>${dir.path}/fontcache</cachedir></fontconfig>") }
        temporary.mkdirs()
        val options = listOf("-Xmx96M", "-Duser.home=${dir.path}", "-Djava.io.tmpdir=${temporary.path}")
        val window = display.child(ReportWindow::class.java.name, "$limit", options = options, variables = mapOf("FONTCONFIG_FILE" to fonts.path))
        content().write(window.outputStream, DETAILS)
        return window
    }

    private fun withoutFonts(folder: String = "/nonexistent", use: (Process) -> Unit) {
        val temporary = dir.resolve("tmp")
        val window = fontless(temporary, folder)
        try {
            display.user("wait")
            val font = temporary.resolve(fonts(temporary).single()).toPath()
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(font)))
            use(window)
            assertTrue(window.waitFor(20, TimeUnit.SECONDS))
            assertEquals(emptyList(), fonts(temporary))
        } finally {
            window.destroyForcibly().waitFor()
        }
    }

    @Test
    fun `a system without fonts has a window too`() = withoutFonts {
        display.user("button:0", "pause")
        assertEquals(DETAILS, display.clipboard())
        display.user("button:4", "gone", "take")
    }

    @Test
    fun `a window that a signal ends leaves no font`() = withoutFonts { it.destroy() }

    @Test
    fun `a system whose only font has no letters for English gets one too`() {
        val folder = dir.resolve("fonts").apply { mkdirs() }
        folder.resolve("other.ttf").writeBytes(WindowFont.make("日本"))
        withoutFonts(folder.path) { display.user("escape") }
    }

    protected fun leavesNoFont() {
        val temporary = dir.resolve("tmp")
        val window = fontless(temporary, limit = SHORT)
        try {
            val output = window.inputStream.bufferedReader().readText()
            assertEquals(WindowProcess.FAILED, window.waitFor(), output)
            assertEquals(emptyList(), fonts(temporary), output)
        } finally {
            window.destroyForcibly().waitFor()
        }
    }

    @Test
    fun `the details open, are copied and close again`() = use { window ->
        val (closed, open) = display.user("wait", "size", "back:6", "enter", "pause", "size").lines()
        assertNotEquals(closed, open)
        assertEquals("800x640", open)
        display.user("tab", "all", "copy", "pause")
        assertEquals(DETAILS, display.clipboard())
        assertEquals(closed, display.user("back:1", "enter", "pause", "size"))
        assertTrue(window.isAlive)
    }

    @Test
    fun `a drag right after a click selects from line to line`() = use {
        display.user("wait", "back:6", "enter", "pause", "drag", "copy", "pause")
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
        assertEquals(listOf("shown", "closed"), said(window).take(2).toList(), windowErrors.readText())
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
        /** Enough for a window that never comes to start. */
        const val SHORT = 6000L
        val DETAILS = (1..200).joinToString("\n") { "\tat line $it ä" }
    }
}

class SwingReportWindowTest : ReportWindowTest() {
    override fun desktop(): WindowDesktop {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        return WindowDisplay(dir)
    }

    @Test
    fun `a narrow screen with large text has all buttons`() {
        val window = display.child(ReportWindow::class.java.name, "${WindowProcess.LIMIT_MS}", options = listOf("-Xmx96M", "-Dsun.java2d.uiScale=2"))
        try {
            content().write(window.outputStream, DETAILS)
            assertTrue(display.user("wait", "size").startsWith("800x")) // twice that would be needed
            display.user("button:1") // of the last line: exit, beside restart
            assertTrue(window.waitFor(20, TimeUnit.SECONDS))
            assertEquals(0, window.exitValue())
        } finally {
            window.destroyForcibly().waitFor()
        }
    }

    @Test
    fun `the largest report with many names fits into the memory of the window`() {
        val names = ReportNames((1..5000).mapTo(HashSet()) { "Tester_$it" }, (1..200).mapTo(HashSet()) { "World of Tester $it" })
        val line = "Tester_77 in World of Tester 5\n"
        val report = line.repeat(CrashReport.MAX_TEXT / line.length)
        val memory = WindowProcess.command(1).single { it.startsWith("-Xmx") }
        val window = display.child(ReportWindow::class.java.name, "${WindowProcess.LIMIT_MS}", options = listOf(memory))
        try {
            content().copy(names = names).write(window.outputStream, report)
            display.user("wait", "button:0", "pause", "pause", "pause")
            assertEquals("<player> in <world>\n".repeat(CrashReport.MAX_TEXT / line.length), display.clipboard())
        } finally {
            window.destroyForcibly().waitFor()
        }
    }

    @Test
    @Timeout(60)
    fun `thousands of long names fit into the memory of the window`() {
        val names = ReportNames(worlds = (1..16_000).mapTo(HashSet()) { "$it ".padEnd(240, 'n') })
        val line = "77 ".padEnd(240, 'n') + "\n"
        val report = line.repeat(CrashReport.MAX_TEXT / line.length)
        val window = display.child(ReportWindow::class.java.name, "${WindowProcess.LIMIT_MS}", options = listOf(WindowProcess.command(1).single { it.startsWith("-Xmx") }))
        try {
            content().copy(names = names).write(window.outputStream, report)
            display.user("wait", "button:0", "pause", "pause")
            assertEquals("<world>\n".repeat(CrashReport.MAX_TEXT / line.length), display.clipboard())
        } finally {
            window.destroyForcibly().waitFor()
        }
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

    @Test
    fun `a window that is given up leaves no font`() {
        (display as WindowCompositor).answers = WindowCompositor.Answers.NONE
        leavesNoFont()
    }

    /** The time until the window says [word], and what it said before, with its errors in the order they came. */
    private fun until(word: String): Pair<Long, List<String>> = use(merged = true) { window ->
        val lines = window.inputStream.bufferedReader().lineSequence()
        display.user("wait")
        val start = System.nanoTime()
        val before = lines.takeWhile { it != word }.toList()
        assertTrue(window.isAlive)
        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) to before
    }

    @Test
    fun `a window counts as shown once it is drawn`() {
        (display as WindowCompositor).drawing = 900
        val (time, before) = until("shown")
        assertTrue(time > 200, "$time")
        assertFalse("ready" in before, "$before")
        assertFalse(before.any { NOT_DRAWN in it }, "$before")
    }

    @Test
    fun `a window that nobody sees is ready a little later, but not shown`() {
        (display as WindowCompositor).drawing = null
        val before = until("ready").second
        assertTrue(before.any { NOT_DRAWN in it }, "$before")
        assertFalse("shown" in before)
        (display as WindowCompositor).drawing = 2500
        assertTrue("ready" in until("shown").second) // once somebody does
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
            display.user("wait", "escape", "gone")
            opened.closed()
            assertEquals(0, window.waitFor())
        }
    }

    @Test
    fun `the client hears late that the second kind of window was drawn`() {
        (display as WindowCompositor).drawing = 2500
        hanging(WindowProcess.LIMIT_MS) { window ->
            display.user("wait")
            val said = window.inputStream.bufferedReader().lineSequence().filter { it == "ready" || it == "shown" }
            assertEquals(listOf("ready", "shown"), said.take(2).toList())
        }
    }

    @Test
    fun `nothing is left when neither X nor Wayland answers in time`() {
        (display as WindowCompositor).delay = 60_000
        hanging(9000) { window ->
            var processes = emptyList<ProcessHandle>()
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
            while (processes.isEmpty()) {
                assertTrue(window.isAlive && System.nanoTime() < end, "no second window")
                Thread.sleep(20)
                processes = window.descendants().toList()
            }
            assertEquals(1, processes.size)
            val output = window.inputStream.bufferedReader().readText()
            assertTrue(window.waitFor(10, TimeUnit.SECONDS))
            assertEquals(WindowProcess.FAILED, window.exitValue(), output)
            assertTrue("The window does not come" in output, output)
            assertFalse("shown" in output.lines(), output)
            for (process in processes) process.onExit().get(10, TimeUnit.SECONDS)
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
            use(limit = SHORT) { window ->
                val output = window.inputStream.bufferedReader().readText()
                assertEquals(WindowProcess.FAILED, window.waitFor(), windowErrors.readText())
                assertFalse("shown" in output.lines() || "ready" in output.lines(), output)
            }
        }
    }

    /** The client ended: nobody reads the output of the window any more. */
    @Test
    fun `why there is no window goes where the errors of the client went`() {
        (display as WindowCompositor).memory = false
        val errors = dir.resolve("errors.txt").apply { writeText("before\n") }
        use(content(restart.copy(streams = listOf("", "", errors.path))), merged = true) { window -> // its errors have no reader either
            window.inputStream.close()
            assertEquals(WindowProcess.FAILED, window.waitFor())
        }
        val text = errors.readText()
        assertTrue(text.startsWith("before\n"), text)
        assertTrue("The window for the crash report does not open" in text && "The compositor takes no pictures from memory" in text, text)
    }

    @Test
    fun `a compositor that is busy for seconds still gets its window`() {
        (display as WindowCompositor).stall = 4500
        assertEquals(0, close("escape"))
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

    @Test
    fun `the idle window waits on the compositor without periodic wakeups`() = use { window ->
        display.user("wait")
        val tasks = File("/proc/${window.pid()}/task")
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        // The Wayland thread, rather than the JVM's housekeeping threads.
        var thread: File? = null
        while (thread == null) {
            thread = tasks.listFiles().orEmpty().firstOrNull { runCatching { "poll" in it.resolve("wchan").readText() }.getOrDefault(false) }
            assertTrue(System.nanoTime() < end, "The window is not waiting on the compositor")
            if (thread == null) Thread.sleep(20)
        }
        val status = thread.resolve("status")
        fun switches() = status.useLines { lines ->
            lines.first { it.startsWith("voluntary_ctxt_switches:") }.substringAfter(':').trim().toLong()
        }
        var before = switches()
        while (true) { // late events of the start
            Thread.sleep(500)
            val now = switches()
            if (now == before) break
            assertTrue(System.nanoTime() < end + TimeUnit.SECONDS.toNanos(10), "The window does not come to rest")
            before = now
        }
        Thread.sleep(2000)
        val increased = switches() - before
        assertTrue(increased <= 4, "The idle event thread woke up $increased times in 2 seconds")
        display.user("escape")
        assertTrue(window.waitFor(10, TimeUnit.SECONDS))
    }

    @Test
    fun `a compositor that answers every poll does not make the window spin`() = use { window ->
        val compositor = display as WindowCompositor
        display.user("wait")
        compositor.startPings()
        val start = System.nanoTime()
        Thread.sleep(1500)
        val seconds = (System.nanoTime() - start) / 1_000_000_000.0
        assertTrue(compositor.pongs >= 5, "The compositor only received ${compositor.pongs} answers")
        // Each event-loop turn can answer twice, since it polls twice to reach GLFW's timers.
        assertTrue(compositor.pongs / seconds <= 220, "The window answered ${compositor.pongs} times in $seconds seconds")
        display.user("escape")
        assertTrue(window.waitFor(10, TimeUnit.SECONDS))
    }

    @Test
    fun `holding Down repeats on a quiet compositor and releasing it stops`() = use {
        val compositor = display as WindowCompositor
        display.user("wait", "tab", "tab", "enter", "pause", "tab", "pause")
        val before = compositor.pictures
        val down = 108 // Linux KEY_DOWN
        compositor.keyboardKey(down, true)
        try {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (compositor.pictures - before < 4) {
                assertTrue(System.nanoTime() < end, "The held key caused ${compositor.pictures - before} updates")
                Thread.sleep(20)
            }
        } finally {
            compositor.keyboardKey(down, false)
        }
        display.user("pause")
        val released = compositor.pictures
        display.user("pause")
        assertEquals(released, compositor.pictures)
    }

    /** The copy waits for its text meanwhile, so the keys after it are still queued. */
    @Test
    fun `nothing the user did is handled once the compositor is gone`(): Unit = use { window ->
        val display = display as WindowCompositor
        display.user("wait")
        display.pastes = false
        display.user("back:5", "enter", "tab", "enter") // copy, then open the folder
        display.end()
        assertTrue(window.waitFor(10, TimeUnit.SECONDS))
        assertEquals(0, window.exitValue())
        assertFailsWith<IllegalStateException> { display.opened(1) }
    }

    @Test
    fun `the window says that LibreBlock crashed`() = use {
        display.user("wait")
        assertEquals("LibreBlock crashed", (display as WindowCompositor).title)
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
            val code = window.waitFor()
            val errors = windowErrors.readText()
            assertEquals(WindowProcess.FAILED, code, errors)
            assertTrue("The compositor takes no pictures from memory" in errors, errors)
            assertFalse("shown" in output.lines(), output)
        }
    }

    private companion object {
        const val NOT_DRAWN = "did not say that it drew the window"
    }
}
