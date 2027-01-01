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
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** packaging/linux/start-check.sh with clients that are only scripts; files say which windows there are, how they are mapped, and which screen takes clicks. */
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
                printf '  Width: $WIDTH\n  Height: $HEIGHT\n  Map State: %s\n' "${'$'}(cat "${'$'}HOME/map")"
            fi
            """.trimIndent()
        )
        val title = ScreenSpec.Title.buttons(WIDTH, HEIGHT).options
        val listing = OptionsSpec.options(WIDTH, HEIGHT).serverListing
        program(
            "bin/xdotool", """
            [ -f "${'$'}HOME/screen" ] || exit 0
            read -r screen < "${'$'}HOME/screen"
            inside() { [ "${'$'}x" -ge "${'$'}1" ] && [ "${'$'}x" -lt "${'$'}((${'$'}1 + ${'$'}3))" ] && [ "${'$'}y" -ge "${'$'}2" ] && [ "${'$'}y" -lt "${'$'}((${'$'}2 + 20))" ]; }
            case "${'$'}*" in
                "mousemove --window 0x200008 "*" click 1")
                    x=${'$'}4 y=${'$'}5
                    if [ "${'$'}screen" = title ] && inside ${title.x} ${title.y} 98; then echo options > "${'$'}HOME/screen"
                    elif [ "${'$'}screen" = options ] && inside ${listing.x} ${listing.y} 150; then echo changed > "${'$'}HOME/screen"; fi ;;
                "key Escape")
                    [ "${'$'}screen" != changed ] || [ ! -d "${'$'}HOME/data/libreblock" ] || echo allowServerListing:false > "${'$'}HOME/data/libreblock/options.txt"
                    echo title > "${'$'}HOME/screen" ;;
                *) exit 1 ;;
            esac
            """.trimIndent()
        )
    }

    private val window = "echo IsViewable > \"\$HOME/map\"; mkdir -p \"\$XDG_DATA_HOME/libreblock/crash-reports\"; echo startedCleanly:false >> \"\$XDG_DATA_HOME/libreblock/options.txt\""
    private val loading = "echo 'Starting the in-game title screen!'"
    private val title = "$loading; echo title > \"\$HOME/screen\""
    private val closes = "echo 'Render window destroyed!'"

    /** Waits for the signal and then does [end] */
    private fun wait(end: String = "$closes; exit 143") = "trap \"$end\" TERM; while :; do sleep 0.1; done"

    private fun check(client: String, variables: Map<String, String> = emptyMap()): Pair<Int, String> {
        val process = ProcessBuilder("sh", "packaging/linux/start-check.sh", program("client", client).path).redirectErrorStream(true).apply {
            val temporary = dir.resolve("tmp").apply { mkdirs() }
            environment() += mapOf("PATH" to "${dir.path}/bin:${System.getenv("PATH")}", "TMPDIR" to temporary.path, "START_LIMIT" to "6", "START_STAY" to "2", "END_LIMIT" to "2") + variables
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
    fun `the client gets nothing of the environment of the user`() {
        val seen = dir.resolve("seen")
        val sentinel = dir.resolve("sentinel").apply { writeText("keep") }
        val inherited = listOf(
            "JAVA_OPTS", "LIBREBLOCK_OPTS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "JAVA_HOME", "CLASSPATH", "LD_PRELOAD_TEST", "WAYLAND_DISPLAY",
            "LIBREBLOCK_START_SCRIPT", "LIBREBLOCK_RESTARTED", "APPIMAGE", "XDG_SESSION_TYPE",
        ).associateWith { sentinel.path } + mapOf("LIBREBLOCK_RESTART_FILE" to sentinel.path, "JAVA_TOOL_OPTIONS" to "-Dsentinel=true")
        // the real client deletes that file first
        val client = "env > '$seen'; rm -f \"\$LIBREBLOCK_RESTART_FILE\"; $window; $title; ${wait()}"
        assertEquals(0 to "The client starts and ends\n", check(client, inherited))
        assertEquals("keep", sentinel.readText())
        val lines = seen.readLines()
        assertFalse(lines.any { "sentinel" in it }, lines.toString())
        val own = setOf(
            "PATH", "HOME", "TMPDIR", "DISPLAY", "LC_ALL", "LIBGL_ALWAYS_SOFTWARE", "ALSOFT_DRIVERS", "LIBREBLOCK_NARRATOR", "JAVA_TOOL_OPTIONS", "DBUS_SESSION_BUS_ADDRESS",
            "XDG_RUNTIME_DIR", "XDG_DATA_HOME", "XDG_CONFIG_HOME", "XDG_CACHE_HOME", "XDG_STATE_HOME",
        )
        assertEquals(emptySet(), lines.map { it.substringBefore('=') }.toSet() - own - setOf("PWD", "SHLVL", "OLDPWD", "_")) // those are of the shell
    }

    @Test
    fun `a title screen behind the loading overlay is no start`() = fails("The title menu does not answer", "$window; $loading; ${wait()}")

    @Test
    fun `a title menu that answers late is a start`() {
        val late = "$window; $loading; (sleep 4; echo title > \"\$HOME/screen\") & ${wait()}"
        assertEquals(0 to "The client starts and ends\n", check(late, mapOf("START_LIMIT" to "20")))
    }

    @Test
    fun `the limit counts the time of a display that hangs`() {
        program("bin/xwininfo", "exec sleep 60")
        val start = System.nanoTime()
        fails("No window with the title screen", "$window; $title; ${wait()}")
        assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(12))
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

    private companion object {
        const val WIDTH = 854
        const val HEIGHT = 480
    }
}
