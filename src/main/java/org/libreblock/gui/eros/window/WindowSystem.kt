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
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.client.crash.Restart
import org.libreblock.util.system.DesktopAPI
import java.io.File
import java.io.IOException
import java.lang.ProcessBuilder.Redirect
import java.util.concurrent.TimeUnit

/** What the window asks of the system: opening things with other programs and starting the client again. */
class WindowSystem(
    private val environment: Map<String, String?>,
    private val variables: Map<String, String> = System.getenv(),
    private val os: OSTypes = PlatformInfo.OS,
    /** How many milliseconds a new client may take to its `main` */
    private val patience: Long = START_MS,
) {
    private val linux = os != OSTypes.WINDOWS && os != OSTypes.MAC
    private val programs = DesktopEntries(variables)

    /** Whether something opens web pages, folders and texts. */
    val browser: Boolean by lazy {
        opens("x-scheme-handler/https") || opener && (browsers(variables["BROWSER"]) + BROWSERS).any { programs.program(it) != null }
    }
    val folders: Boolean by lazy { opens("inode/directory") }
    val texts: Boolean by lazy { opens("text/plain") }

    private val opener by lazy { !linux || programs.program("xdg-open") != null }

    /** `BROWSER` is a list of commands, `%s` in one is the address. */
    private fun browsers(list: String?) = list.orEmpty().split(':').map { it.trim().substringBefore(' ') }.filter { it.isNotEmpty() }

    /** Asks for the default program of [type] and whether it is still there. Without an answer `xdg-open` counts, which knows more ways. */
    private fun opens(type: String): Boolean {
        if (!linux) return true
        if (!opener) return false
        if (WindowProcess.sandboxed) return true // the desktop outside is asked
        val types = programs.program("xdg-mime") ?: return true
        return try {
            val process = builder(listOf(types.path, "query", "default", type)).redirectError(Redirect.DISCARD).start()
            process.outputStream.close()
            if (!process.waitFor(QUERY_MS, TimeUnit.MILLISECONDS)) {
                process.destroy()
                return true
            }
            val entries = process.inputStream.bufferedReader().readText().split(';', '\n').map { it.trim() }
            entries.any { it.isNotEmpty() && programs.works(it) }
        } catch (_: Exception) {
            true
        }
    }

    /** A process with the variables of the client, not with those of the window. */
    private fun builder(command: List<String>) = ProcessBuilder(command).apply {
        for ((name, value) in this@WindowSystem.environment) if (value == null) environment() -= name else environment() += name to value
    }

    /** Opens [target], a link or a file, with the program the system has for it; [failed] runs on another thread when that does not work. */
    fun open(target: String, failed: () -> Unit) {
        val process = builder(DesktopAPI.command(os, target)).redirectOutput(Redirect.DISCARD).redirectError(Redirect.DISCARD).start()
        process.outputStream.close()
        if (os != OSTypes.WINDOWS) process.onExit().thenAccept { if (it.exitValue() != 0) failed() } // explorer never ends with 0
    }

    /** What the program of Java gets. */
    internal fun arguments(restart: Restart): List<String> {
        val command = restart.options.toMutableList()
        if (restart.options.none { it.startsWith(NATIVE) }) command += "$NATIVE=ALL-UNNAMED" // was in the manifest of the jar
        command += listOf("-cp", System.getProperty("java.class.path"), Restart.MAIN)
        command += restart.arguments
        return command
    }

    /** Starts the client again once the one that crashed has ended, on the same terminal. */
    fun restart(restart: Restart) {
        while (running(restart)) Thread.sleep(WAIT_MS)
        val file = Restart.file(arguments(restart))
        file.deleteOnExit() // the window may be ended meanwhile
        val builder = builder(listOf(WindowProcess.java(File(System.getProperty("java.home")), os), "@$file"))
        builder.environment() += mapOf(Restart.RESTARTED to "true", Restart.FILE to file.path)
        try {
            val process = start(restart, builder)
            val end = System.nanoTime() + patience * 1_000_000L
            while (file.exists() && process.isAlive && System.nanoTime() < end) Thread.sleep(WAIT_MS)
            if (!file.exists()) return
            if (!process.isAlive) throw IOException("Java ends with code ${process.exitValue()}")
            process.destroyForcibly().waitFor(QUERY_MS, TimeUnit.MILLISECONDS)
            throw IOException("Java does not get ready in time")
        } finally {
            file.delete()
        }
    }

    private fun start(restart: Restart, builder: ProcessBuilder): Process {
        val (input, output, error) = restart.streams.map { path -> path.takeIf { it.isNotEmpty() }?.let(::File) }
        if (input != null) builder.redirectInput(input)
        builder.redirectOutput(output?.let(Redirect::appendTo) ?: Redirect.DISCARD)
        builder.redirectError(error?.let(Redirect::appendTo) ?: Redirect.DISCARD)
        val process = try {
            builder.start()
        } catch (failure: IOException) {
            if (input == null && output == null && error == null) throw failure
            // the terminal was closed
            builder.redirectInput(Redirect.PIPE).redirectOutput(Redirect.DISCARD).redirectError(Redirect.DISCARD).start()
        }
        if (builder.redirectInput() == Redirect.PIPE) process.outputStream.close()
        return process
    }

    /** Whether the client that crashed is still there. */
    internal fun running(restart: Restart): Boolean {
        val process = ProcessHandle.of(restart.pid).orElse(null) ?: return false
        if (!process.isAlive) return false
        val started = Restart.started(restart.pid)
        if (started != null && restart.started != null && started != restart.started) return false // another one with its number
        return !linux || !ended(Restart.stat(restart.pid)?.first(), File("/proc/${restart.pid}/task").list()?.size)
    }

    companion object {
        private const val QUERY_MS = 2000L
        private const val WAIT_MS = 50L

        private const val START_MS = 20_000L
        private const val NATIVE = "--enable-native-access"
        private val ENDED = setOf("Z", "X")

        /**
         * Whether a process of Linux in this [state] has ended: it keeps its entry until somebody asks for its exit code. Its first thread may end before
         * the others, and where the number of [threads] can not be read that tells nothing: the next look finds no process if it is gone.
         */
        internal fun ended(state: String?, threads: Int?) = state in ENDED && threads != null && threads <= 1

        /** Those xdg-open tries when the desktop names none. */
        private val BROWSERS = listOf(
            "x-www-browser", "firefox", "iceweasel", "seamonkey", "mozilla", "epiphany", "konqueror", "chromium", "chromium-browser", "google-chrome",
            "www-browser",
        )
    }
}
