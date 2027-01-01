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

import de.bixilon.kutil.os.OSTypes
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.crash.Restart
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import javax.swing.JButton
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the window offers on which system. */
@DisabledOnOs(OS.WINDOWS)
class WindowSystemTest {
    @TempDir
    lateinit var dir: File

    private fun program(name: String, script: String = "exit 0") = dir.resolve(name).apply { writeText("#!/bin/sh\n$script\n"); setExecutable(true) }

    private fun system(vararg variables: Pair<String, String>, os: OSTypes = OSTypes.LINUX): WindowSystem {
        val own = mapOf("PATH" to dir.path, "XDG_DATA_HOME" to dir.path, "XDG_DATA_DIRS" to dir.resolve("shared").path)
        return WindowSystem(mapOf("PATH" to "${dir.path}:/usr/bin:/bin"), own + variables, os)
    }

    private fun entry(name: String, text: String) = dir.resolve("applications/$name").apply {
        parentFile.mkdirs()
        writeText("[Desktop Action new]\nExec=/none\n[Desktop Entry]\nName=x\n$text\n[Desktop Action other]\nExec=/none\n")
    }

    private fun names(system: WindowSystem, clipboard: Boolean = true, file: String? = "/r/x.txt", restart: Restart? = RESTART): List<String> {
        val content = WindowContent("header", null, file, restart = restart)
        val panel = ReportPanel(content, "details", object : ReportWindow.Actions(content, system) {
            override val clipboard = clipboard
            override fun copy(text: String) = Unit
            override fun close() = Unit
            override fun resize() = Unit
            override fun later(action: () -> Unit) = action()
        })
        return panel.stops.map { (it as JButton).text }
    }

    @Test
    fun `everything is there where it works`() {
        program("xdg-open")
        assertEquals(listOf("/r/x.txt", "Show details", "Copy report", "Open folder", "Report", "Restart", "Exit"), names(system()))
        assertTrue(system().browser)
        for (os in listOf(OSTypes.WINDOWS, OSTypes.MAC)) assertTrue(names(system(os = os)).size == 7 && system(os = os).browser)
    }

    @Test
    fun `buttons that can not work are left out`() {
        assertEquals(listOf("Show details", "Copy report", "Report", "Restart", "Exit"), names(system())) // nothing opens anything
        assertFalse(system().browser)
        program("xdg-open")
        program("xdg-mime", "case \$3 in inode/*) echo files.desktop ;; esac")
        program("files")
        entry("files.desktop", "Exec=files %u")
        program("x")
        assertEquals(listOf("Show details", "Copy report", "Open folder", "Report", "Restart", "Exit"), names(system())) // without a browser it shows the address
        assertFalse(system().browser)
        assertEquals(listOf("Show details", "Open folder", "Restart", "Exit"), names(system("BROWSER" to "x"), clipboard = false))
        assertEquals(listOf("Show details", "Copy report", "Report", "Exit"), names(system("BROWSER" to "x"), file = null, restart = null))
        assertTrue(system("BROWSER" to "x").browser)
    }

    @Test
    fun `a default program that is gone hides its button`() {
        program("xdg-open")
        program("xdg-mime", "case \$3 in inode/*) echo 'org-my-files.desktop' ;; text/*) echo editor.desktop ;; *) echo browser.desktop ;; esac")
        assertEquals(listOf("Show details", "Copy report", "Report", "Restart", "Exit"), names(system())) // no entries
        assertFalse(system().browser)
        entry("org/my-files.desktop", "Exec=\"${dir.path}/my files\" %u")
        entry("editor.desktop", "TryExec=editor\nExec=xdg-open")
        entry("browser.desktop", "Exec=${dir.path}/browser --new")
        assertEquals(listOf("Show details", "Copy report", "Report", "Restart", "Exit"), names(system())) // no programs
        assertFalse(system().browser)
        program("my files")
        assertEquals(listOf("Show details", "Copy report", "Open folder", "Report", "Restart", "Exit"), names(system()))
        assertFalse(system().browser)
        program("editor")
        program("browser")
        assertEquals(7, names(system()).size)
        assertTrue(system().browser)
        entry("editor.desktop", "DBusActivatable=true")
        assertTrue(system().texts)
    }

    @Test
    fun `the program in BROWSER has to be there`() {
        program("xdg-open")
        program("xdg-mime")
        assertFalse(system("BROWSER" to "gone:other %s").browser)
        program("other")
        assertTrue(system("BROWSER" to "gone:other %s").browser)
    }

    @Test
    fun `a browser that is only installed counts`() {
        program("xdg-open")
        program("xdg-mime")
        assertFalse(system().browser)
        assertFalse(system().folders)
        program("firefox")
        assertTrue(system().browser)
    }

    @Test
    fun `the client starts with the same options`() {
        val command = system().arguments(RESTART)
        val options = listOf("-Xmx1G", "-Da=b c", "--enable-native-access=ALL-UNNAMED")
        val expected = options + listOf("-cp", System.getProperty("java.class.path"), Restart.MAIN, "--width", "5")
        assertEquals(expected, command)
        val given = RESTART.copy(options = listOf("--enable-native-access=x"))
        assertEquals(1, system().arguments(given).count { it.startsWith("--enable-native-access") })
    }

    @Test
    fun `options from the environment stay there`() {
        val environment = mapOf("JAVA_TOOL_OPTIONS" to "-Da=1 '-Db=x y'", "JDK_JAVA_OPTIONS" to "-Dc=\"3 4\"", "_JAVA_OPTIONS" to "-Da=1")
        assertEquals(listOf("-Da=1", "-Xmx1G"), Restart.options(listOf("-Da=1", "-Db=x y", "-Dc=3 4", "-Da=1", "-Xmx1G", "-Da=1"), environment))
        assertEquals(listOf("-Xmx1G"), Restart.options(listOf("-Xmx1G"), emptyMap()))
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `the client that crashed counts as running until its last thread ended`() {
        val client = ProcessBuilder("sleep", "60").start()
        val restart = RESTART.copy(pid = client.pid(), started = Restart.started(client.pid()))
        // counted from the start of the system: a clock that is set changes nothing
        assertEquals(Restart.stat(client.pid())!![19].toLong(), restart.started)
        assertTrue(system().running(restart))
        assertTrue(system().running(restart.copy(started = null)))
        assertFalse(system().running(restart.copy(started = restart.started!! + 1))) // another process with its number
        client.destroyForcibly().waitFor()
        assertFalse(system().running(restart))
        // ended, but nobody asked for its code
        val parent = ProcessBuilder("sh", "-c", "sleep 0 & echo \$!; exec sleep 60").start()
        try {
            val pid = parent.inputStream.bufferedReader().readLine().toLong()
            val end = System.nanoTime() + 5_000_000_000
            while (Restart.stat(pid)!!.first() != "Z") check(System.nanoTime() < end)
            val ended = RESTART.copy(pid = pid, started = Restart.started(pid))
            assertFalse(system().running(ended))
        } finally {
            parent.destroyForcibly().waitFor()
        }
    }

    /** It waits for a debugger before its `main`. */
    @Test
    fun `a new client that does not get ready is ended and counts as a failure`() {
        fun files() = File(System.getProperty("java.io.tmpdir")).list().orEmpty().filter { it.startsWith("libreblock") && it.endsWith(".args") }.toSet()
        val hanging = "-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:0"
        val restart = RESTART.copy(pid = Long.MAX_VALUE, options = listOf(hanging))
        val children = ProcessHandle.current().children().toList().toSet()
        val before = files()
        val system = WindowSystem(emptyMap(), patience = 3000L)
        val started = CompletableFuture.supplyAsync {
            val end = System.nanoTime() + 3_000_000_000L
            var found: ProcessHandle? = null
            while (found == null && System.nanoTime() < end) found = ProcessHandle.current().children().filter { it !in children }.findFirst().orElse(null)
            found
        }
        try {
            val error = assertFailsWith<IOException> { system.restart(restart) }
            assertEquals("Java does not get ready in time", error.message)
            assertFalse(started.join()!!.isAlive)
            assertEquals(emptySet(), ProcessHandle.current().children().toList().toSet() - children)
            assertEquals(emptySet(), files() - before)
        } finally {
            started.join()?.destroyForcibly()
        }
    }

    @Test
    fun `a process without a first thread goes on with its others`() {
        assertTrue(WindowSystem.ended("Z", 1))
        assertTrue(WindowSystem.ended("X", 0))
        assertFalse(WindowSystem.ended("Z", 2))
        assertFalse(WindowSystem.ended("Z", null)) // they can not be read
        assertFalse(WindowSystem.ended("S", 1))
        assertFalse(WindowSystem.ended(null, 1))
    }

    companion object {
        private val RESTART = Restart(1, null, listOf("-Xmx1G", "-Da=b c"), listOf("--width", "5"))
    }
}
