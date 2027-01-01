/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util.crash

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.libreblock.commands.nodes.RootNode
import org.libreblock.gui.eros.Eros
import org.libreblock.gui.eros.window.WindowProcess
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.commands.CrashCommand
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The crash command of the console ends the client as a real crash does. */
class CrashReportTest {
    @TempDir
    lateinit var dir: File
    private val helper get() = dir.resolve("java/started")

    /** The output of a process that crashes on a display, with a Java for the window that only leaves a file. */
    private fun crash(disabled: Boolean): String {
        val fake = dir.resolve("java/bin/java")
        fake.parentFile.mkdirs()
        fake.writeText("#!/bin/sh\ntouch '${helper.path}'\n")
        fake.setExecutable(true)
        val java = File(System.getProperty("java.home"), "bin/java").path
        val command = listOf(java, "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"))
        val log = dir.resolve("output.log")
        val process = ProcessBuilder(command + listOf(CrashReportProcess::class.java.name, dir.path, "$disabled")).redirectErrorStream(true).apply {
            redirectOutput(log)
            environment() -= setOf(WindowProcess.SWITCH, "WAYLAND_DISPLAY", "APPIMAGE", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS")
            environment() += "DISPLAY" to ":none"
        }.start()
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Crash process did not exit")
            val output = log.readText().replace("\r\n", "\n")
            assertEquals(if (OS.WINDOWS.isCurrentOs) -1 else 255, process.exitValue(), output)
            return output.substringAfter("$READY\n")
        } finally {
            process.destroyForcibly()
        }
    }

    private fun file(): File {
        val file = dir.resolve("crash-reports").listFiles()!!.single()
        assertTrue(file.isFile)
        assertTrue(Regex("""crash-\d{4}-\d\d-\d\d_\d\d\.\d\d\.\d\d-client\.txt""").matches(file.name), file.name)
        return file
    }

    private fun report() = file().readText().replace("\r\n", "\n")

    @Test
    fun `crash writes and prints the report without a window`() {
        val output = crash(disabled = true)
        val report = report()
        assertTrue("Description: Unexpected error\n\njava.lang.Throwable: Intended crash!" in report, report)
        val (logged, printed) = output.trimEnd().lines().partition { "[FATAL]" in it } // the log has its own thread
        assertTrue("Game crashed: Unexpected error" in logged.single(), output)
        assertEquals("$report\n#@!@# Game crashed! Crash report saved to: #@!@# ${file().absolutePath}", printed.joinToString("\n"), output) // nothing else, no error either
        assertFalse(helper.exists())
        assertEquals("0", dir.resolve("children").readText())
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // the other Java is a script
    fun `the same crash starts the process of the window where it is allowed`() {
        val output = crash(disabled = false)
        assertTrue(report() in output, output)
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!helper.exists()) check(System.nanoTime() < end) { output }
    }
}

private const val READY = "ready to crash"

object CrashReportProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        RunConfiguration.home = File(args[0]).toPath()
        Eros.disabled = args[1].toBoolean()
        CrashReportUtil.save(CrashReportUtil.createCrashReport(null), File(args[0], "before")) // Java itself needs its folder until all is loaded
        System.setProperty("java.home", File(args[0], "java").path)
        Runtime.getRuntime().addShutdownHook(Thread { File(args[0], "children").writeText("${ProcessHandle.current().children().count()}") })
        println(READY)
        RootNode().apply { addChild(CrashCommand.node) }.execute("crash")
    }
}
