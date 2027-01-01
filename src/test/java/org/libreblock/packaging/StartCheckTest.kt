/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.packaging

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** packaging/linux/start-check.sh with clients that are only scripts; a file says which windows there are, and how they are mapped. */
@EnabledOnOs(OS.LINUX)
class StartCheckTest {
    @TempDir
    lateinit var dir: File

    private fun program(name: String, script: String) = dir.resolve(name).apply { parentFile.mkdirs(); writeText("#!/bin/sh\n$script\n"); setExecutable(true) }

    @BeforeEach
    fun prepare() {
        program("bin/Xvfb", "echo 99 >&3; exec sleep 60")
        program(
            "bin/xwininfo", """
            if [ "${'$'}1" = -root ]; then
                echo '     0x200001 (has no name): ()  1x1+0+0  +0+0'
                [ ! -f "${'$'}HOME/map" ] || echo '     0x200008 "LibreBlock 1.2.3* 26.4 | FPS: 46.3": ("libreblock" "org.libreblock.LibreBlock")  854x480+213+272  +213+272'
                [ ! -f "${'$'}HOME/crashed" ] || echo '     0x200009 "LibreBlock crashed": ("libreblock" "libreblock")  854x480+213+272  +213+272'
            else
                echo "  Map State: ${'$'}(cat "${'$'}HOME/map")"
            fi
            """.trimIndent()
        )
    }

    private val window = "echo IsViewable > \"\$HOME/map\"; mkdir -p \"\$XDG_DATA_HOME/libreblock/crash-reports\""
    private val title = "echo 'Starting the in-game title screen!'"
    private val closes = "echo 'Render window destroyed!'"

    /** Waits for the signal and then does [end] */
    private fun wait(end: String = "$closes; exit 143") = "trap \"$end\" TERM; while :; do sleep 0.1; done"

    private fun check(client: String): Pair<Int, String> {
        val process = ProcessBuilder("sh", "packaging/linux/start-check.sh", program("client", client).path).redirectErrorStream(true).apply {
            val temporary = dir.resolve("tmp").apply { mkdirs() }
            environment() += mapOf("PATH" to "${dir.path}/bin:${System.getenv("PATH")}", "TMPDIR" to temporary.path, "START_LIMIT" to "3", "START_STAY" to "2", "END_LIMIT" to "2")
        }.start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS))
        assertEquals(emptyList(), dir.resolve("tmp").list()!!.toList())
        return process.exitValue() to output
    }

    private fun fails(reason: String, client: String) {
        val (code, output) = check(client)
        assertEquals(reason, output.lines().first())
        assertEquals(1, code)
    }

    @Test
    fun `a client that starts and ends`() = assertEquals(0 to "The client starts and ends\n", check("$window; $title; ${wait()}"))

    @Test
    fun `nothing of the user is touched`() {
        val seen = dir.resolve("seen")
        val java = File(System.getProperty("java.home"), "bin/java").path
        check("env > '$seen'; '$java' -XshowSettings:properties -version >> '$seen' 2>&1; $window; $title; ${wait()}")
        val lines = seen.readLines()
        fun value(name: String) = lines.last { it.trim().startsWith("$name=") || it.trim().startsWith("$name = ") }.substringAfter('=').trim()
        val home = value("HOME")
        assertTrue(home.startsWith("${dir.path}/tmp/"), home)
        assertEquals(home, value("user.home"))
        for (name in listOf("TMPDIR", "XDG_RUNTIME_DIR", "XDG_DATA_HOME", "XDG_CONFIG_HOME", "XDG_CACHE_HOME", "XDG_STATE_HOME", "java.io.tmpdir", "java.util.prefs.userRoot")) {
            assertTrue(value(name).startsWith("$home/"), name)
        }
        assertEquals(":99", value("DISPLAY"))
        assertFalse(lines.any { it.startsWith("WAYLAND_DISPLAY=") })
    }

    @Test
    fun `a client that hangs before its window is shown`() = fails("No window with the title screen", "$window; echo IsUnMapped > \"\$HOME/map\"; $title; ${wait()}")

    @Test
    fun `a client that hangs while it loads`() = fails("No window with the title screen", "$window; ${wait()}")

    @Test
    fun `a window that goes away`() = fails("The window did not stay", "$window; $title; sleep 1.5; echo IsUnMapped > \"\$HOME/map\"; ${wait()}")

    @Test
    fun `a window that hangs is not closed`() = fails("The window hung: it was not closed", "$window; $title; ${wait("exit 143")}")

    @Test
    fun `a client that does not end`() = fails("The client does not end", "$window; $title; ${wait(":")}")

    @Test
    fun `a client that ends by itself`() {
        fails("The client ended before its title screen", "exit 0")
        fails("The client did not stay", "$window; $title; sleep 1.5; exit 0")
    }

    @Test
    fun `a client that crashes`() {
        fails("The client crashed", "touch \"\$HOME/crashed\"; ${wait()}")
        fails("The client ended with 134", "$window; $title; ${wait("$closes; exit 134")}")
        fails("There is a crash report", "$window; $title; touch \"\$XDG_DATA_HOME/libreblock/crash-reports/crash.txt\"; ${wait()}")
    }

    @Test
    fun `a client with its data somewhere else`() = fails("The client has its data somewhere else", "$window; rm -r \"\$XDG_DATA_HOME/libreblock\"; $title; ${wait()}")

    @Test
    fun `the client says what the check looks for`() {
        val sources = listOf("LibreBlock.kt", "gui/rendering/Rendering.kt").map { File("src/main/java/org/libreblock/$it").readText() }
        for ((source, text) in sources.zip(listOf("Starting the in-game title screen", "Render window destroyed"))) {
            assertTrue("{ \"$text" in source && "grep -q '$text'" in File("packaging/linux/start-check.sh").readText(), text)
        }
    }
}
