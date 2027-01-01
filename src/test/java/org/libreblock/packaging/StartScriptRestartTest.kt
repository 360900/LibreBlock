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

package org.libreblock.packaging

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** packaging/linux/libreblock.sh with a client that is only a script. */
@DisabledOnOs(OS.WINDOWS)
class StartScriptRestartTest {
    @TempDir
    lateinit var dir: File

    private fun start(client: String, bundled: Boolean, path: String = System.getenv("PATH"), configure: ProcessBuilder.() -> Unit = {}): Process {
        val script = File("packaging/linux/libreblock.sh").copyTo(dir.resolve("bin/libreblock"), overwrite = true)
        dir.resolve("lib/libreblock/bin").mkdirs()
        dir.resolve("lib/libreblock/bin/libreblock").apply { writeText("#!/bin/sh\n$client\n"); setExecutable(true) }
        return ProcessBuilder("sh", script.path, "--width", "a b").redirectErrorStream(true).apply {
            environment() -= listOf("APPIMAGE", "LIBREBLOCK_RESTARTED", "LIBREBLOCK_START_SCRIPT")
            environment() += mapOf("XDG_RUNTIME_DIR" to dir.path, "PATH" to path)
            if (bundled) environment() += "APPIMAGE" to "/x"
            configure()
        }.start()
    }

    private fun run(client: String, bundled: Boolean, input: String = ""): Pair<Int, String> {
        val process = start(client, bundled)
        process.outputStream.use { it.write(input.toByteArray()) }
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(10, TimeUnit.SECONDS))
        return process.exitValue() to output
    }

    private val echo = "echo \"\$1|\$2|\${LIBREBLOCK_RESTARTED-}|\$(cat)\""
    private val press = "touch \"\$LIBREBLOCK_START_SCRIPT/restart\""

    private fun left() = dir.list()!!.filter { it.startsWith("libreblock.") }

    @Test
    fun `an installed client is the process itself`() = assertEquals(85 to "--width|a b||in\n", run("$echo; exit 85", false, "in"))

    @Test
    fun `a bundled client starts again when its window asks for it`() {
        val (code, output) = run("$echo; [ \"\${LIBREBLOCK_RESTARTED-}\" ] && exit 3; $press; exit 255", true, "in")
        assertEquals("--width|a b||in\n--width|a b|true|\n", output)
        assertEquals(3, code)
        assertEquals(emptyList(), left())
    }

    /** A socket can't be opened by its path. */
    @Test
    fun `a client starts when every descriptor is taken`() {
        val taken = "import os, socket, sys; pair = socket.socketpair(); s = os.dup(pair[0].fileno()); [os.dup2(s, fd) for fd in (0, *range(3, 10))]; " +
            "[os.set_inheritable(fd, True) for fd in (0, *range(3, 10))]; os.execvp(sys.argv[1], sys.argv[1:])"
        val process = start("echo run; exit 3", true) { command(listOf("python3", "-c", taken) + command()) }
        assertEquals("run\n", process.inputStream.bufferedReader().readText())
        assertTrue(process.waitFor(10, TimeUnit.SECONDS))
        assertEquals(3, process.exitValue())
    }

    @Test
    fun `each press starts it once, whatever its code is`() {
        assertEquals(85 to "run\n", run("echo run; exit 85", true))
        val count = dir.resolve("count")
        val twice = "echo run; echo x >> '$count'; [ \$(wc -l < '$count') -gt 2 ] || $press; exit 85"
        assertEquals(85 to "run\nrun\nrun\n", run(twice, true))
        assertEquals(emptyList(), left())
    }

    @Test
    fun `the script stays while a closed window holds the copied report`() {
        val process = start(holding, true)
        val output = process.inputStream.bufferedReader()
        val window = ProcessHandle.of(output.readLine().toLong()).get()
        try {
            assertNull(output.readLine()) // it does not hold the output
            assertFalse(process.waitFor(1500, TimeUnit.MILLISECONDS))
            window.destroy()
            assertTrue(process.waitFor(10, TimeUnit.SECONDS))
            assertEquals(255, process.exitValue())
            assertEquals(emptyList(), left())
        } finally {
            window.destroy()
            process.destroy()
        }
    }

    /** A client that ends, with [command] as the window that holds the report. */
    private fun holding(command: String) =
        "$command > /dev/null 2>&1 & echo \$!; stat=\$(cat /proc/\$!/stat); set -- \${stat##*) }; echo \"\$! \${20}\" > \"\$LIBREBLOCK_START_SCRIPT/clipboard\"; exit 255"

    private val holding = holding("sleep 60")

    @Test
    fun `the script does not wait for ever`() {
        val seconds = dir.resolve("seconds")
        dir.resolve("quick").mkdirs()
        // only the script runs out of time quickly
        dir.resolve("quick/sleep").apply { writeText("#!/bin/sh\n[ \"\$1\" = 1 ] || exec /bin/sleep \"\$@\"\necho >> '$seconds'\n"); setExecutable(true) }
        val process = start(holding, true, "${dir.resolve("quick")}:${System.getenv("PATH")}")
        val window = ProcessHandle.of(process.inputStream.bufferedReader().readLine().toLong()).get()
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS))
            window.onExit().get(10, TimeUnit.SECONDS)
            assertTrue(seconds.readLines().size in 310..312)
            assertEquals(255, process.exitValue())
        } finally {
            window.destroy()
        }
    }

    @Test
    fun `a signal goes to the process that holds the report once the client has ended`() {
        val process = start(holding, true)
        val window = ProcessHandle.of(process.inputStream.bufferedReader().readLine().toLong()).get()
        try {
            assertFalse(process.waitFor(500, TimeUnit.MILLISECONDS))
            process.toHandle().destroy()
            assertTrue(process.waitFor(10, TimeUnit.SECONDS))
            window.onExit().get(10, TimeUnit.SECONDS)
            assertEquals(255, process.exitValue())
        } finally {
            window.destroy()
        }
    }

    @Test
    fun `another process with the number of the one that held the report is left alone`() {
        val other = ProcessBuilder("sleep", "60").start()
        try {
            assertEquals(255, run("echo '${other.pid()} 1' > \"\$LIBREBLOCK_START_SCRIPT/clipboard\"; exit 255", true).first)
            assertTrue(other.isAlive)
        } finally {
            other.destroyForcibly()
        }
    }

    /** Only the script's own seconds pass quickly. */
    private fun quick(): String {
        val sleep = dir.resolve("quick/sleep").apply { parentFile.mkdirs() }
        sleep.writeText("#!/bin/sh\n[ \"\$1\" = 1 ] || exec /bin/sleep \"\$@\"\nexec /bin/sleep 0.01\n")
        sleep.setExecutable(true)
        return "${sleep.parent}:${System.getenv("PATH")}"
    }

    @Test
    fun `a client that takes no signal is ended by force, after the time to save its worlds`() {
        val process = start("trap '' TERM; echo \$\$; while :; do /bin/sleep 0.05; done", true, quick())
        val client = ProcessHandle.of(process.inputStream.bufferedReader().readLine().toLong()).get()
        try {
            val start = System.nanoTime()
            process.toHandle().destroy()
            assertTrue(process.waitFor(30, TimeUnit.SECONDS))
            assertTrue(System.nanoTime() - start > 2_000_000_000L) // 200 of its seconds
            assertFalse(client.isAlive)
            assertEquals(137, process.exitValue())
            assertEquals(emptyList(), left())
        } finally {
            client.destroyForcibly()
        }
    }

    @Test
    fun `a window that takes no signal does not hold the script either`() {
        val process = start(holding("sh -c 'trap \"\" TERM; while :; do /bin/sleep 0.05; done'"), true, quick())
        val window = ProcessHandle.of(process.inputStream.bufferedReader().readLine().toLong()).get()
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS))
            window.onExit().get(10, TimeUnit.SECONDS)
            assertEquals(255, process.exitValue())
        } finally {
            window.destroyForcibly()
        }
    }

    @Test
    fun `a bundled client keeps its code`() {
        assertEquals(255, run("exit 255", true).first)
    }

    @Test
    fun `a hangup keeps redirected streams on restart`() {
        val ready = dir.resolve("ready")
        val stdout = dir.resolve("stdout")
        val stderr = dir.resolve("stderr")
        val client = """
            if [ -n "${'$'}{LIBREBLOCK_RESTARTED-}" ]; then
                read -r input || exit 99
                echo "restarted: ${'$'}input"
                echo "restarted error" >&2
                exit 7
            fi
            trap '$press; exit 255' HUP
            touch '${ready.path}'
            while :; do sleep 0.05; done
        """.trimIndent()
        val process = start(client, true) {
            redirectErrorStream(false)
            redirectOutput(stdout)
            redirectError(stderr)
        }
        try {
            process.outputStream.bufferedWriter().use { it.write("kept input\n") }
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (!ready.exists()) {
                assertTrue(process.isAlive && System.nanoTime() < end)
                Thread.sleep(20)
            }
            assertEquals(0, ProcessBuilder("kill", "-HUP", process.pid().toString()).start().waitFor())
            assertTrue(process.waitFor(10, TimeUnit.SECONDS))
            assertEquals("restarted: kept input\n", stdout.readText())
            assertEquals("restarted error\n", stderr.readText())
            assertEquals(7, process.exitValue())
            assertEquals(emptyList(), left())
        } finally {
            process.descendants().forEach(ProcessHandle::destroyForcibly)
            process.destroyForcibly()
        }
    }

    @Test
    fun `ending the script ends a bundled client`() {
        val process = start("trap 'echo ended; exit 7' TERM; echo ready; while :; do sleep 0.05; done", true)
        val output = process.inputStream.bufferedReader()
        assertEquals("ready", output.readLine())
        process.toHandle().destroy() // the one of the process closes its output
        assertEquals("ended", output.readLine())
        assertTrue(process.waitFor(10, TimeUnit.SECONDS))
        assertEquals(7, process.exitValue())
    }
}
