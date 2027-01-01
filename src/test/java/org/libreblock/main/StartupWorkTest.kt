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

package org.libreblock.main

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.libreblock.gui.eros.window.WindowDisplay
import org.libreblock.gui.eros.window.WindowProcess
import java.io.File
import java.util.concurrent.TimeUnit
import javax.tools.ToolProvider
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Timeout(240)
class StartupWorkTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `whoever waits gets the failure`() {
        val error = NoClassDefFoundError("assets")
        assertSame(error, assertFailsWith<NoClassDefFoundError> { StartupWork { throw error }.await() })
        var done = false
        StartupWork { done = true }.await()
        assertTrue(done)
    }

    /** The real start, with [first] before the classes and assets of the client; without a [display] there is none. */
    private fun start(
        first: File?,
        vararg arguments: String = arrayOf("--headless"),
        options: List<String> = emptyList(),
        prefix: List<String> = emptyList(),
        display: String? = null,
    ): Process {
        val path = listOfNotNull(first?.path, System.getProperty("java.class.path")).joinToString(File.pathSeparator)
        val command = prefix + listOf(
            File(System.getProperty("java.home"), "bin/java").path, "-Xmx1G", "--enable-native-access=ALL-UNNAMED",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}", *options.toTypedArray(), "-cp", path, "org.libreblock.LibreBlock", "--no-updater",
            "--home", dir.resolve("home").path, "--accessToken", "quite-a-secret", *arguments,
        )
        return ProcessBuilder(command).redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.PIPE).apply {
            for (name in listOf("DATA", "CONFIG", "CACHE")) environment()["XDG_${name}_HOME"] = dir.resolve(name).path
            environment() -= setOf("DISPLAY", "WAYLAND_DISPLAY", WindowProcess.SWITCH)
            if (display != null) environment()["DISPLAY"] = display
        }.start()
    }

    private fun crashed(first: File): String {
        val process = start(first)
        try {
            val output = process.inputStream.bufferedReader().readText()
            assertTrue(process.waitFor(10, TimeUnit.SECONDS), output)
            assertEquals(255, process.exitValue(), output)
            assertTrue("quite-a-secret" !in output, output)
            return dir.resolve("home/crash-reports").listFiles()!!.single().readText()
        } finally {
            process.destroyForcibly()
        }
    }

    private fun broken(name: String, content: String) = dir.resolve("broken").apply { resolve(name).apply { parentFile.mkdirs() }.writeText(content) }
    private fun information() = broken("assets/libreblock/version.json", "nothing")

    /** Its output is a pipe without any room left that nobody reads. */
    private fun full(code: Int, vararg arguments: String, first: File? = null, options: List<String> = emptyList()): List<File> {
        dir.resolve("home").deleteRecursively()
        val pipe = dir.resolve("full").apply { delete() }
        val fill = "mkfifo '$pipe'; exec 3<>'$pipe'; dd if=/dev/zero of='$pipe' bs=4096 oflag=nonblock 2>/dev/null; exec \"\$@\" >&3 2>&3"
        val process = start(first, *arguments, options = options, prefix = listOf("sh", "-c", fill, "sh"))
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "still running after ${arguments.toList()}")
            assertEquals(code, process.exitValue(), "${arguments.toList()}")
            return dir.resolve("home/crash-reports").listFiles().orEmpty().toList()
        } finally {
            process.destroyForcibly()
        }
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `an output that takes nothing holds back no way the start fails`() {
        assertTrue("JsonParseException" in full(255, "--headless", first = information()).single().readText())
        val file = dir.resolve("file").apply { writeText("no folder") }
        assertTrue("Loading native libraries" in full(253, "--headless", options = listOf("-Djna.tmpdir=$file")).single().readText())
        assertTrue("quick play" in full(255, "--headless", "--quickPlaySingleplayer=a", "--quickPlayMultiplayer=b").single().readText())
        assertEquals(emptyList(), full(251, "--headless", "--width", "wide"))
        assertEquals(emptyList(), full(0)) // the window can not open
    }

    /** Classes that are broken stand for whatever fails there, memory for example. */
    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a failure before or in the arguments, or of the log, still leaves a report`() {
        val classes = listOf("client/crash/Restart", "terminal/arguments/LogArgument", "util/logging/Log")
        for (name in classes) {
            val first = broken("org/libreblock/$name.class", "no class")
            full(255, "--headless", first = first)
            // without the options it is in the usual folder, not in that of --home
            val report = dir.walk().single { it.isFile && it.parentFile.name == "crash-reports" }
            val text = report.readText()
            report.delete()
            assertTrue("ClassFormatError" in text || "NoClassDefFoundError" in text, "$name: $text")
            assertTrue("quite-a-secret" !in text, "$name: $text")
            first.deleteRecursively()
        }
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `only the option itself starts without a window`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        WindowDisplay(dir).use { display ->
            // the second fails before the options are read
            for (failure in listOf({ information() }, { broken("org/libreblock/util/logging/ArgumentSecrets.class", "no class") })) {
                val first = failure()
                for ((arguments, window) in listOf(arrayOf("--headless") to false, arrayOf("--", "--headless") to true)) {
                    val process = start(first, *arguments, display = display.display)
                    val output = process.inputStream.bufferedReader().readText()
                    assertEquals(255, process.waitFor(), output)
                    if (window) display.user("wait", "escape", "gone") else assertFailsWith<AssertionError> { display.user("wait:3") }
                }
            }
        }
    }

    /** A window in place of the real one only writes down what it is to show. */
    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a profiles folder that can not be entered is no crash for the window`() {
        val source = dir.resolve("source/ReportWindow.java").apply { parentFile.mkdirs() }
        source.writeText("""package org.libreblock.gui.eros.window; public class ReportWindow { public static void main(String[] arguments) throws Exception {
            java.nio.file.Path file = java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "content.part");
            java.nio.file.Files.write(file, System.in.readAllBytes()); java.nio.file.Files.move(file, file.resolveSibling("content")); } }""")
        val first = dir.resolve("first").apply { mkdirs() }
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-d", first.path, source.path))
        val profiles = dir.resolve("profiles").apply { mkdirs() }
        assumeTrue(profiles.setExecutable(false) && !profiles.canExecute()) // root enters everything
        try {
            val process = start(first, "--profiles", profiles.path, options = listOf("-Djava.io.tmpdir=${dir.path}"), display = ":4242")
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(255, process.waitFor(), output)
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            while (!dir.resolve("content").exists()) { assertTrue(System.nanoTime() < end, output); Thread.sleep(20) }
            val lines = dir.resolve("content").readLines()
            assertTrue("header=crash.unwritable" in lines && "unreported=true" in lines, lines.toString())
        } finally {
            profiles.setExecutable(true)
        }
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a profiles folder that can not be made opens the window`() {
        assumeTrue(WindowDisplay.available, "Xvfb is needed")
        val profiles = dir.resolve("file").apply { writeText("no folder") }.resolve("profiles")
        WindowDisplay(dir).use { display ->
            val process = start(null, "--profiles", profiles.path, display = display.display)
            val output = process.inputStream.bufferedReader().readText()
            assertEquals(255, process.waitFor(), output)
            val text = "Can not create the settings folder"
            assertTrue(text in output, output)
            display.user("wait", "tab", "enter", "pause", "tab", "all", "copy", "pause")
            assertTrue(text in display.clipboard(), display.clipboard())
            display.user("escape", "gone", "take")
        }
        assertEquals(0, dir.resolve("home/crash-reports").list()?.size ?: 0)
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a report that can not be made keeps the options that failed and their exit code`() {
        val first = broken("org/libreblock/util/crash/CrashReportBuilder.class", "no class")
        val process = start(first, "--headless", "--quickPlaySingleplayer=a", "--quickPlayMultiplayer=b")
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(255, process.waitFor(), output)
        val report = dir.resolve("home/crash-reports").listFiles()!!.single().readText()
        for (text in listOf(output, report)) assertTrue("Only one quick play option can be used" in text, text)
        assertTrue("The full report could not be made: java.lang.ClassFormatError" in report, report)
    }

    @Test
    fun `a start whose build information can not be read ends with a report`() {
        val report = crashed(information())
        assertTrue("Description: Pre-bootstrap" in report, report)
        assertTrue("JsonParseException" in report, report)
    }

    @Test
    fun `a start without its assets ends with a report`() {
        val report = crashed(broken("org/libreblock/assets/IntegratedAssets.class", "no class"))
        assertTrue("Description: Pre-bootstrap" in report, report)
        assertTrue("ClassFormatError" in report, report)
    }

    @Test
    fun `a normal start gets through`() {
        val process = start(null)
        try {
            val output = StringBuilder()
            for (line in process.inputStream.bufferedReader().lineSequence()) {
                output.appendLine(line)
                if ("boot sequence finished" in line) break
            }
            assertTrue("boot sequence finished" in output, output.toString())
            assertEquals(0, dir.resolve("home/crash-reports").list()?.size ?: 0)
        } finally {
            process.destroyForcibly().waitFor()
        }
    }
}
