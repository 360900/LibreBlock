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

import com.sun.jna.NativeLibrary
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.libreblock.LibreBlock
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashActivity
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.crash.Restart
import org.libreblock.client.quickplay.QuickPlay
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.WindowCreationException
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.arguments.CommandLineArguments
import org.libreblock.util.logging.ArgumentSecrets
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.PrintWriter
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Processes that crash, with the real way to the window and from there to a new start. */
@EnabledOnOs(OS.LINUX)
@Timeout(120)
class CrashRestartTest {
    @TempDir
    lateinit var dir: File
    private val started get() = dir.resolve("started")
    private val home get() = dir.resolve("home")
    private val reports get() = home.resolve("crash-reports").listFiles().orEmpty()

    private fun arguments(phase: String) = arrayOf(phase, started.path) + arrayOf(
        "--home", home.path, "--width", "500", "--accessToken", SECRET, "--connect", "--address", "localhost", "--quickPlayMultiplayer=localhost",
        "--account", "Tester",
    )

    @ParameterizedTest
    @ValueSource(strings = ["startup", "natives", "loop", "memory", "shutdown", "command"])
    fun `restart after a crash`(phase: String) {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            display.replaceClient(Again::class.java.name)
            val client = display.child(Crashing::class.java.name, *arguments(phase), options = listOf("-Xmx300M", "-Dtest.option=a b", "-Dtest.password=$FLAG"))
            try {
                val output = client.inputStream.bufferedReader().readText()
                assertTrue(client.waitFor(30, TimeUnit.SECONDS), output)
                assertEquals(if (phase == "natives") 253 else if (phase == "shutdown") 250 else 255, client.exitValue(), output)
                display.user("wait")
                for (process in processes().filter { ReportWindow::class.java.name in it }) {
                    for (secret in listOf(SECRET, FLAG)) assertFalse(secret in process, process)
                }
                val report = reports.single().readText()
                for (text in listOf(output, report)) for (secret in listOf(SECRET, FLAG)) assertFalse(secret in text, text)
                assertTrue(report.lines().first { it.isNotBlank() } in output, output) // printed
                display.user("wait", "button:3")
                // --connect, --address and quick play are gone, the rest is as before, and the client that crashed has ended
                assertEquals("a b|$FLAG|500|${home.path}|false as Tester|Off|ended|||end", ReportWindowTest.Started.read(started), output)
            } finally {
                client.destroyForcibly()
            }
        }
    }

    @Test
    fun `the copied report has no part of a secret`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            val flags = listOf(
                """-Dtest.json={\"password\":\"k1w\\\"k2w k3w\",\"b\":1}""",
                "-Dtest.shell=--password 'k4w'\\''k5w --k6w' --last 7", "-Dtest.list=--password k9w,tail=k0w",
            )
            val secrets = arrayOf("--password", "--k7w", "--proxyPass", "k8w")
            val message = "refused k1w\"k2w k3w, k4w'k5w --k6w, --k7w and k8w, k9w,tail=k0w by Tester"
            val client = display.child(Crashing::class.java.name, *arguments("command"), *secrets, options = listOf("-Xmx300M") + flags, variables = mapOf(MESSAGE to message))
            try {
                display.user("wait", "button:0", "pause")
                val copied = display.clipboard()
                val saved = reports.single().readText()
                assertTrue("Tester" in saved)
                assertEquals(saved.replace("Tester", "<player>"), copied)
                assertTrue("refused <hidden>, <hidden>, <hidden> and <hidden>, <hidden>" in copied, copied)
                assertTrue("JVM Flags: 1 total; -Xmx300M\n" in copied, copied) // none of the others
                assertFalse(Regex("k\\dw") in copied, copied)
            } finally {
                client.destroyForcibly()
            }
        }
    }

    /** A start that ends without a crash, with one sentence in a window and the text in the terminal as before. */
    @ParameterizedTest
    @CsvSource(
        "window,0,Can not open a window: no driver,false",
        "arguments --connect --address localhost --singleplayer 00000000-0000-0000-0000-000000000000,251,--singleplayer can not be combined,false",
        "arguments --window-api none,251,--window-api none only works with --no-rendering,false",
        "arguments --render-api none,251,--render-api none only works with --no-rendering,false",
        "arguments --quickPlayRealms x --quickPlayMultiplayer y,255,Only one quick play option can be used,true",
        "arguments --quickPlayPath x --quickPlayPath y,255,--quickPlayPath was given more than once,true",
    )
    fun `a start that fails has its own window`(phase: String, code: Int, text: String, report: Boolean) {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            display.replaceClient(Again::class.java.name)
            val client = display.child(Crashing::class.java.name, *arguments(phase), options = listOf("-Xmx300M"))
            try {
                val output = client.inputStream.bufferedReader().readText()
                assertTrue(client.waitFor(30, TimeUnit.SECONDS), output)
                assertEquals(code, client.exitValue(), output)
                assertTrue(text in output, output)
                assertEquals(if (report) 1 else 0, reports.size)
                if (!report) { // the text of the terminal
                    display.user("wait", "tab", "enter", "pause", "tab", "all", "copy", "pause")
                    val details = display.clipboard()
                    assertTrue(text in details && details.lines().all { it in output }, "$details\n$output")
                    if (phase == "window") assertEquals("no GLX\n$text", details)
                }
                display.user("wait", if (report) "button:3" else "button:0") // restart
                assertTrue("false as Tester|Off|ended" in ReportWindowTest.Started.read(started), output)
            } finally {
                client.destroyForcibly()
            }
        }
    }

    /** The one of an AppImage waits for its window, so it is there to tell. */
    @Test
    fun `the client logs why there is no window`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            val variables = mapOf("APPIMAGE" to "/some.AppImage", "DISPLAY" to ":4242")
            val client = display.child(Crashing::class.java.name, *arguments("loop"), options = listOf("-Xmx300M"), variables = variables)
            try {
                val output = output(client).get(60, TimeUnit.SECONDS)
                assertEquals(255, client.waitFor(), output)
                assertTrue("The window for the report ended with code 1 before it was there" in output, output)
                assertTrue("AWTError" in output, output)
            } finally {
                clean(client)
            }
        }
    }

    /** A mistyped option is no contradiction: the terminal has it. */
    @Test
    fun `a wrong option opens no window`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            val client = display.child(Crashing::class.java.name, *arguments("arguments --width wide"), options = listOf("-Xmx300M"))
            val output = client.inputStream.bufferedReader().readText()
            assertEquals(251, client.waitFor(), output)
            assertTrue("WINDOWS=0" in output, output)
        }
    }

    /** The command lines anybody can read. */
    private fun processes() = ProcessHandle.allProcesses().toList().mapNotNull { process ->
        runCatching { File("/proc/${process.pid()}/cmdline").readText().replace('\u0000', ' ') }.getOrNull()
    }

    @Test
    fun `the new client has the terminal and the environment of the old one`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        assumeTrue(File("/usr/bin/script").canExecute(), "script is needed")
        WindowDisplay(dir).use { display ->
            display.replaceClient(Again::class.java.name)
            val variables = mapOf("JAVA_TOOL_OPTIONS" to "-Dtest.option=tool", "SHELL" to "/bin/sh")
            val client = display.child(Crashing::class.java.name, *arguments("loop"), options = listOf("-Xmx300M"), variables = variables) { command ->
                // the terminal is there as long as its shell
                listOf("/usr/bin/script", "-qec", command.joinToString(" ") { "'$it'" } + "; sleep 60", "/dev/null")
            }
            try {
                display.user("wait", "button:3")
                val values = ReportWindowTest.Started.read(started).split('|')
                assertEquals("tool", values.first())
                assertEquals("-Dtest.option=tool", values[7])
                val terminals = values[8].split(' ')
                assertEquals(3, terminals.size, values.toString())
                assertTrue(terminals.first().startsWith("/dev/pts/"), values.toString())
                assertEquals(1, terminals.toSet().size, values.toString())
                assertTrue(client.inputStream.bufferedReader().lineSequence().any { "again on the terminal" in it })
            } finally {
                client.descendants().forEach(ProcessHandle::destroyForcibly)
                client.destroyForcibly()
            }
        }
    }

    @Test
    fun `the new client detaches when another terminal reuses the old path`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        val c = NativeLibrary.getInstance("c")
        val masters = mutableListOf<Int>()
        fun terminal(): String {
            val fd = c.getFunction("posix_openpt").invokeInt(arrayOf(2 or 0x80000)) // O_RDWR | O_CLOEXEC
            check(fd >= 0) { "No PTY master" }
            masters += fd
            assertEquals(0, c.getFunction("grantpt").invokeInt(arrayOf(fd)))
            assertEquals(0, c.getFunction("unlockpt").invokeInt(arrayOf(fd)))
            return c.getFunction("ptsname").invokeString(arrayOf(fd), false)
        }

        try {
            val old = terminal()
            WindowDisplay(dir).use { display ->
                display.replaceClient(Again::class.java.name)
                val client = display.child(Crashing::class.java.name, *arguments("loop"), options = listOf("-Xmx300M")) {
                    listOf("sh", "-c", """exec "${'$'}@" < '$old' > '$old' 2>&1""", "sh") + it
                }
                try {
                    assertTrue(client.waitFor(30, TimeUnit.SECONDS))
                    display.user("wait")
                    LibC.close(masters.removeFirst())
                    // Keep this test's masters open until the old path names one of ours again.
                    assertTrue((1..64).any { terminal() == old }, "PTY path $old was not reused")
                    display.user("button:3")
                    val streams = ReportWindowTest.Started.read(started).split('|')
                    assertEquals(listOf("", "end"), streams.takeLast(2), streams.toString())
                } finally {
                    clean(client)
                }
            }
        } finally {
            masters.forEach(LibC::close)
        }
    }

    /** What [process] writes, read beside the test. */
    private fun output(process: Process) = CompletableFuture<String>().apply {
        Thread {
            val text = StringBuilder()
            runCatching { process.inputStream.bufferedReader().forEachLine(text::appendLine) }
            complete(text.toString())
        }.apply { isDaemon = true; start() }
    }

    /** All that this test started, also through others: the folder is in the variables of each. */
    private fun own(type: String) = ProcessHandle.allProcesses().toList().filter { process ->
        fun read(name: String) = runCatching { File("/proc/${process.pid()}/$name").readText() }.getOrDefault("")
        dir.path in read("environ") && type in read("cmdline")
    }

    private fun windows() = own(ReportWindow::class.java.name)

    private fun clean(client: Process) {
        client.descendants().forEach(ProcessHandle::destroyForcibly)
        client.destroyForcibly()
        own("java").forEach(ProcessHandle::destroyForcibly)
    }

    private fun send(signal: String, process: ProcessHandle) = assertEquals(0, ProcessBuilder("kill", "-$signal", "${process.pid()}").start().waitFor())

    private fun ends(process: ProcessHandle, seconds: Long = 15) = runCatching { process.onExit().get(seconds, TimeUnit.SECONDS) }.isSuccess

    /** A shell ignores Ctrl+C for what it starts in the background, and that goes on to the processes here. */
    private fun assumeInterrupts() {
        val ignored = File("/proc/self/status").readLines().first { it.startsWith("SigIgn:") }.substringAfter(':').trim().toULong(16)
        assumeTrue(ignored and 2UL == 0UL, "Ctrl+C is ignored here")
    }

    /** Of `xterm -e libreblock` for example: the end of the client hangs up what still runs there. The library for native calls may be what failed. */
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `the window outlives a terminal that ends with the client`(natives: Boolean) {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        assumeTrue(File("/usr/bin/script").canExecute(), "script is needed")
        WindowDisplay(dir).use { display ->
            display.replaceClient(Again::class.java.name)
            val options = listOf("-Xmx300M") + if (natives) emptyList() else listOf("-Djna.nosys=true", "-Djna.nounpack=true")
            val client = display.child(Crashing::class.java.name, *arguments("loop"), options = options, variables = mapOf("SHELL" to "/bin/sh")) { command ->
                listOf("/usr/bin/script", "-qec", "exec " + command.joinToString(" ") { "'$it'" }, "/dev/null")
            }
            val output = output(client)
            try {
                assertTrue(client.waitFor(60, TimeUnit.SECONDS))
                val text = output.get(10, TimeUnit.SECONDS)
                display.user("wait", "button:3")
                assertEquals("", ReportWindowTest.Started.read(started).split('|')[8], text) // no terminal is left
            } finally {
                clean(client)
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["HUP", "INT", "TERM"])
    fun `a hangup leaves the window, and each signal ends the new client`(signal: String) {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        if (signal == "INT") assumeInterrupts()
        WindowDisplay(dir).use { display ->
            display.replaceClient(Again::class.java.name)
            val client = display.child(Crashing::class.java.name, *arguments("loop"), options = listOf("-Xmx300M"), variables = mapOf(STAY to "true"))
            output(client)
            try {
                display.user("wait")
                val window = windows().single()
                repeat(2) { send("HUP", window) }
                Thread.sleep(500)
                assertTrue(window.isAlive)
                display.user("wait", "button:3")
                ReportWindowTest.Started.read(started)
                assertTrue(ends(window))
                val again = own("java").single()
                send(signal, again)
                assertTrue(ends(again))
                assertEquals(emptyList(), own("java"))
            } finally {
                clean(client)
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `the package launcher and its crash window survive a hangup and leave after Exit`(wayland: Boolean) {
        if (wayland) assumeTrue(WindowCompositor.available, "The libraries of Wayland are needed") else assumeTrue(WindowDisplay.available, "Xvfb is needed")
        val launcher = dir.resolve("bin/libreblock").apply { parentFile.mkdirs() }
        File("packaging/linux/libreblock.sh").copyTo(launcher)
        launcher.setExecutable(true)
        dir.resolve("lib/libreblock/bin/libreblock").apply {
            parentFile.mkdirs()
            writeText("#!/bin/sh\nexec \"\$@\"\n")
            setExecutable(true)
        }
        val runtime = dir.resolve("run").apply { mkdir() }
        val desktop = if (wayland) WindowCompositor(dir) else WindowDisplay(dir)
        desktop.use { display ->
            val runtimePath = display.variables["XDG_RUNTIME_DIR"] ?: runtime.path
            val client = display.child(
                Crashing::class.java.name, *arguments("command"), options = listOf("-Xmx300M"),
                variables = mapOf("APPIMAGE" to "/some.AppImage", "XDG_RUNTIME_DIR" to runtimePath),
                prefix = { listOf(launcher.path) + it },
            )
            output(client)
            try {
                display.user("wait")
                val crash = client.children().toList().single()
                val window = crash.children().toList().single { it.info().command().orElse("").endsWith("/java") }
                send("HUP", window)
                send("HUP", client.toHandle())
                Thread.sleep(500)
                assertTrue(client.isAlive)
                assertTrue(crash.isAlive)
                assertTrue(window.isAlive)
                display.user("button:4")
                assertTrue(client.waitFor(20, TimeUnit.SECONDS))
                assertEquals(255, client.exitValue())
                assertTrue(ends(window, 20))
                assertTrue(ends(crash, 20))
                assertTrue(File(runtimePath).list().orEmpty().none { it.startsWith("libreblock.") })
            } finally {
                clean(client)
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["INT", "TERM"])
    fun `other signals end the window`(signal: String) {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        if (signal == "INT") assumeInterrupts()
        WindowDisplay(dir).use { display ->
            val client = display.child(Crashing::class.java.name, *arguments("loop"), options = listOf("-Xmx300M"))
            output(client)
            try {
                display.user("wait")
                val window = windows().single()
                send(signal, window)
                assertTrue(ends(window))
            } finally {
                clean(client)
            }
        }
    }

    @Test
    fun `a restart that fails leaves the window, which still outlives its terminal, and nothing else`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        fun files() = File(System.getProperty("java.io.tmpdir")).list().orEmpty().filter { it.startsWith("libreblock") && it.endsWith(".args") }.toSet()
        val before = files()
        WindowDisplay(dir).use { display ->
            display.replaceClient("not.There")
            val client = display.child(Crashing::class.java.name, *arguments("loop"), options = listOf("-Xmx300M"))
            output(client)
            try {
                display.user("wait", "button:3")
                Thread.sleep(3000)
                val window = own("java").single()
                assertEquals(emptySet(), files() - before)
                send("HUP", window)
                Thread.sleep(500)
                assertTrue(window.isAlive)
                display.user("wait", "escape")
                assertTrue(ends(window))
                assertEquals(emptyList(), own("java"))
            } finally {
                clean(client)
            }
        }
    }

    /** An AppImage waits until the window is closed: its game rests meanwhile, also when another thread crashed. */
    @ParameterizedTest
    @ValueSource(strings = ["command", "teardown"])
    fun `a client does not draw behind its window, also while its session does not close`(phase: String) {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            val client = display.child(Crashing::class.java.name, *arguments(phase), options = listOf("-Xmx300M"), variables = mapOf("APPIMAGE" to "/some.AppImage"))
            val output = output(client)
            try {
                display.user("wait")
                Thread.sleep(1000)
                val frames = dir.resolve("frames").readText()
                assertTrue(frames.toInt() > 0)
                val render = File("/proc/${client.pid()}/task").listFiles()!!.single {
                    runCatching { it.resolve("comm").readText().trim() == "Audit rendering" }.getOrDefault(false)
                }
                fun wakeups() = render.resolve("status").useLines { lines ->
                    lines.first { it.startsWith("voluntary_ctxt_switches:") }.substringAfter(':').trim().toLong()
                }
                val before = wakeups()
                Thread.sleep(1000)
                assertEquals(frames, dir.resolve("frames").readText())
                val increased = wakeups() - before
                assertTrue(increased <= 1, "The held render thread woke up $increased times in one second")
                assertTrue(client.isAlive)
                assertEquals("false", dir.resolve("visible").readText()) // the own window is gone
                if (phase == "teardown") return
                display.user("wait", "escape")
                assertTrue(client.waitFor(10, TimeUnit.SECONDS))
                assertEquals(255, client.exitValue(), output.get(10, TimeUnit.SECONDS))
            } finally {
                clean(client)
            }
        }
    }

    /** What the new client reads and writes when the one before was started by [shell], where `"$@"` is its command. */
    private fun streams(shell: String, input: String? = null): String {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        return WindowDisplay(dir).use { display ->
            display.replaceClient(Again::class.java.name)
            val client = display.child(Crashing::class.java.name, *arguments("loop"), options = listOf("-Xmx300M")) { listOf("/bin/sh", "-c", shell, "sh") + it }
            try {
                display.user("wait", "button:3")
                input?.let { client.outputStream.write(it.toByteArray()); client.outputStream.flush() }
                ReportWindowTest.Started.read(started).substringAfterLast('|')
            } finally {
                client.descendants().forEach(ProcessHandle::destroyForcibly)
                client.destroyForcibly()
            }
        }
    }

    @Test
    fun `the new client goes on in the files of the old one, and reads nothing`() {
        dir.resolve("in").writeText("first\nsecond\n")
        assertEquals("end", streams("cd '${dir.path}'; exec \"$@\" < in > out 2> err"))
        val output = dir.resolve("out").readText()
        assertTrue(output.indexOf("---- LibreBlock Crash Report ----") in 0 until output.indexOf("again on the terminal"), output)
        assertTrue("again as an error" in dir.resolve("err").readText())
    }

    @Test
    fun `a program behind the old client gets its end, the new one writes nothing there`() {
        assertEquals("end", streams("cd '${dir.path}'; echo first | \"$@\" 2>&1 | { cat > out; touch ended; }"))
        assertTrue(dir.resolve("ended").exists())
        val output = dir.resolve("out").readText()
        assertTrue("---- LibreBlock Crash Report ----" in output, output)
        assertFalse("again on the terminal" in output || "again as an error" in output, output)
    }

    /** With job control the shell has the terminal back once the old client ended: the new one is in its background. */
    @ParameterizedTest
    @CsvSource("false,read typed", "true,error")
    fun `the new client reads the terminal only without a shell on it`(jobs: Boolean, expected: String) {
        assumeTrue(File("/usr/bin/script").canExecute(), "script is needed")
        val command = dir.resolve("command")
        val shell = "for word; do printf \"'%s' \" \"\$word\"; done > '${command.path}'; SHELL=/bin/sh exec script -qefc \"${if (jobs) "set -m;" else ""} . '${command.path}'; sleep 60\" '${dir.path}/typescript'"
        assertEquals(expected, streams(shell, "typed\n"))
        assertTrue("again on the terminal" in dir.resolve("typescript").readText())
    }

    /** Nobody reads the output, and there is no room left in the pipe. */
    @ParameterizedTest
    @CsvSource("startup,255", "loop,255", "command,255")
    fun `an output that takes nothing holds back neither the file nor the window`(phase: String, code: Int) {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            val client = display.child(Crashing::class.java.name, *arguments(phase), options = listOf("-Xmx300M"), variables = mapOf(FULL to "true"))
            try {
                display.user("wait")
                assertTrue("crash test" in reports.single().readText())
                assertTrue(client.waitFor(ClientCrashes.HALT_MS + 5000, TimeUnit.MILLISECONDS))
                assertEquals(code, client.exitValue())
            } finally {
                client.destroyForcibly()
            }
        }
    }

    private fun crash(phase: String, code: Int, vararg options: String): String {
        val command = listOf(File(System.getProperty("java.home"), "bin/java").path, "-Xmx300M", *options, "-cp", System.getProperty("java.class.path"))
        val process = ProcessBuilder(command + Crashing::class.java.name + arguments(phase)).redirectErrorStream(true).apply {
            environment() -= setOf("DISPLAY", "WAYLAND_DISPLAY", WindowProcess.SWITCH, Restart.SCRIPT)
        }.start()
        try {
            val output = process.inputStream.bufferedReader().readText()
            assertTrue(process.waitFor(30, TimeUnit.SECONDS))
            assertEquals(code, process.exitValue(), output)
            assertTrue("WINDOWS=0" in output, output)
            assertFalse(started.exists())
            return output
        } finally {
            process.destroyForcibly()
        }
    }

    @Test
    fun `without a display the report is written and printed, and the code stays`() {
        val classes = dir.resolve("classes")
        val output = crash("loop", 255, "-Xlog:class+load:file=${classes.path}")
        assertTrue("---- LibreBlock Crash Report ----" in output, output)
        assertTrue(reports.single().readText().trim() in output, output)
        val loaded = classes.readText()
        assertTrue("${ClientCrashes::class.java.name} " in loaded)
        assertFalse("org.libreblock.client.crash.CrashNames " in loaded) // nobody needs the names
    }

    @ParameterizedTest
    @CsvSource("command then loop,255", "loop then command,255", "loop then shutdown,255")
    fun `a second crash meanwhile makes no second report`(phase: String, code: Int) {
        val output = crash(phase, code)
        assertTrue("first crash" in reports.single().readText(), output)
        assertFalse("second crash" in output, output)
    }

    @ParameterizedTest
    @CsvSource("command broken,255", "loop broken,255", "startup broken,255")
    fun `an error that breaks the report still leaves a small one`(phase: String, code: Int) {
        val output = crash(phase, code)
        val report = reports.single().readText()
        assertTrue("The full report could not be made: java.lang.IllegalStateException: no message" in report, report)
        assertTrue("BrokenError" in report, report)
        assertTrue(report.trim() in output, output)
    }

    /** One whose text can not be made. */
    private class BrokenError : RuntimeException() {
        override val message: String get() = throw IllegalStateException("no message")
    }

    object Crashing {
        private val full = ArrayList<ByteArray>()

        private fun fill() {
            var size = 1 shl 24
            while (size >= 16) try {
                full += ByteArray(size)
            } catch (error: OutOfMemoryError) {
                if (size == 16) throw error
                size /= 2
            }
        }

        private fun crash(way: String, error: Throwable) {
            when (way) {
                "startup" -> ClientCrashes.startup("Pre-bootstrap", error)
                "natives" -> ClientCrashes.natives(error)
                "loop" -> ClientCrashes.crash(error)
                "shutdown" -> ClientCrashes.shutdown(error)
                "command" -> Thread { ClientCrashes.crash(error) }.apply { start(); join() } // of the console
                "teardown" -> ClientCrashes.sequence(
                    CrashReport("crash test", error), null, fill = {}, stop = { Thread.sleep(60_000) },
                    show = { file, text -> ClientCrashes.show(CrashActivity.UNKNOWN, error, file, text) },
                )
                "memory" -> try {
                    fill()
                } catch (error: OutOfMemoryError) {
                    ClientCrashes.crash(error)
                }
            }
        }

        /** Crashes on another thread while the report of the first is made. */
        private class Meanwhile(private val way: String) : RuntimeException("first crash") {
            private var done = false

            override fun printStackTrace(writer: PrintWriter) {
                if (!done) {
                    done = true
                    Thread { crash(way, IllegalStateException("second crash")) }.apply { isDaemon = true; start() }.join(1000)
                }
                super.printStackTrace(writer)
            }
        }

        /** A window that only keeps in [file] whether it is visible. */
        private fun window(file: File): Window {
            file.writeText("true")
            return Proxy.newProxyInstance(Window::class.java.classLoader, arrayOf(Window::class.java)) { _, method, arguments ->
                when (method.name) {
                    "getVisible" -> file.readText().toBoolean()
                    "setVisible" -> file.writeText("${arguments[0]}")
                    else -> null
                }
            } as Window
        }

        /** A game that only counts its frames in [file]; as one that recovers from low memory it runs no tasks. */
        private fun draw(file: File) {
            fun set(type: Class<*>, name: String, instance: Any, value: Any) = type.getDeclaredField(name).apply { isAccessible = true }.set(instance, value)
            val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
            set(RenderContext::class.java, "state\$delegate", context, observed(RenderingStates.RUNNING))
            set(RenderContext::class.java, "rendering", context, UnsafeUtil.UNSAFE.allocateInstance(Rendering::class.java))
            set(RenderContext::class.java, "window", context, window(file.resolveSibling("visible")))
            var frames = 0
            Thread({
                while (true) RenderLoop.frame(context, draw = {
                    file.resolveSibling("frame").apply { writeText("${++frames}") }.renameTo(file)
                    Thread.sleep(10)
                    if (frames % 2 == 0) throw IllegalStateException()
                }, fail = {})
            }, "Audit rendering").apply { isDaemon = true; start() }
        }

        @JvmStatic
        fun main(arguments: Array<String>) = try {
            run(arguments)
        } catch (error: Throwable) {
            error.printStackTrace()
            Runtime.getRuntime().halt(99) // other threads would keep it
        }

        private fun run(arguments: Array<String>) {
            if (WindowProcess.bound) draw(File(arguments[1]).resolveSibling("frames"))
            RunConfiguration.home = Path.of(arguments[3])
            Restart.begin(arguments.drop(1))
            ArgumentSecrets.register(arguments.toList())
            CommandLineArguments.raw = arguments.toList()
            ClientCrashes.enabled = true
            ClientCrashes.reserve()
            ClientCrashes.prepare()
            DefaultThreadPool.awaitIdle(10.seconds) // memory runs out long after the start
            Runtime.getRuntime().addShutdownHook(Thread { System.err.println("WINDOWS=${ProcessHandle.current().children().count()}") })
            if (System.getenv(FULL) != null) {
                Thread { FileOutputStream(FileDescriptor.out).let { while (true) it.write(ByteArray(4096)) } }.apply { isDaemon = true; start() }
                Thread.sleep(1000)
            }
            val words = arguments[0].split(' ')
            if (words[0] == "arguments") CommandLineArguments.parse((listOf("--home", arguments[3]) + words.drop(1)).toTypedArray())
            if (words[0] == "window") {
                val error = RuntimeException(WindowCreationException("Can not open a window: no driver", "no GLX".also(::println)))
                ClientCrashes.warnWindowFailure(error)?.let { ClientCrashes.refuse(CrashActivity.NO_WINDOW, 0, it) }
            }
            crash(words[0], if (words.size == 1) IllegalStateException(System.getenv(MESSAGE) ?: "crash test") else if (words[1] == "broken") BrokenError() else Meanwhile(words[2]))
        }
    }

    /** The new start, with the real command line. */
    object Again {
        private fun running(argument: String) = ProcessHandle.allProcesses().anyMatch { process ->
            val line = process.info().commandLine().orElse("")
            Crashing::class.java.name in line && argument in line && "/java" in line.substringBefore(' ')
        }

        /** The next line of the input, if it comes soon. */
        private fun read(): String {
            val line = CompletableFuture.supplyAsync {
                try {
                    FileInputStream(FileDescriptor.`in`).bufferedReader().readLine()?.let { "read $it" } ?: "end"
                } catch (_: IOException) {
                    "error"
                }
            }
            return line.completeOnTimeout("nothing", 3, TimeUnit.SECONDS).join()
        }

        private fun stream(number: Int) = Files.readSymbolicLink(Path.of("/proc/self/fd/$number")).toString().takeIf { it.startsWith("/dev/pts/") }

        @JvmStatic
        fun main(arguments: Array<String>) {
            val line = File("/proc/self/cmdline").readText() // anybody can read it
            check(SECRET !in line && FLAG !in line) { line }
            Restart.begin(arguments.toList())
            CommandLineArguments.parse(arguments.drop(1).toTypedArray())
            val values = listOf(
                System.getProperty("test.option"), System.getProperty("test.password"), RenderingOptions.width, RunConfiguration.home,
                "${CommandLineArguments.connect.requested} as ${CommandLineArguments.connect.account}", QuickPlay.requested, if (running(arguments[0])) "running" else "ended",
                System.getenv("JAVA_TOOL_OPTIONS").orEmpty(), (0..2).mapNotNull(::stream).joinToString(" "), read(),
            )
            println("again on the terminal")
            System.err.println("again as an error")
            val part = File(arguments[0] + ".part")
            part.writeText(values.joinToString("|"))
            part.renameTo(File(arguments[0]))
            System.out.flush()
            if (System.getenv(STAY) != null) Thread.sleep(60_000)
            Runtime.getRuntime().halt(0)
        }
    }

    private companion object {
        const val SECRET = "quite-a-secret"
        const val FLAG = "another-secret"
        const val STAY = "STAY_OPEN"
        const val FULL = "FULL_OUTPUT"
        const val MESSAGE = "ERROR_MESSAGE"
    }
}
