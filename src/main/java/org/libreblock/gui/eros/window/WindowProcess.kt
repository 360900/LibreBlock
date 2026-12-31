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
import org.libreblock.client.crash.CrashActivity
import org.libreblock.client.crash.Hangup
import org.libreblock.client.crash.Restart
import org.libreblock.gui.eros.Eros
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.system.exitProcess

/**
 * Opens the crash window in a small Java process of its own: it needs nothing of the client, whose graphics driver, window, assets or
 * memory may be what failed, and never touches the thread of GLFW. While nothing is wrong there is no process and no toolkit.
 */
object WindowProcess {
    /** The exit code of a window that could not be shown */
    const val FAILED = 1
    /** `off` in this variable: crashes open no window */
    const val SWITCH = "LIBREBLOCK_CRASH_WINDOW"
    private const val SANDBOX = "/.flatpak-info"

    // what the process of the window says on its output
    private const val SHOWN = "shown"
    private const val CLOSED = "closed"

    /** The file for the start script with the number and the start time of a process that holds a copied report. */
    private const val CLIPBOARD = "clipboard"

    /** All a window has until its first picture is on the screen: for the start of its process, its input and a second kind of window. */
    const val LIMIT_MS = 18_000L
    private const val EXIT_MS = 2_000L
    const val LINGER_MS = 5 * 60 * 1000L

    /** Whether there is a screen to open a window on. */
    fun display(os: OSTypes, environment: Map<String, String>): Boolean {
        if (os == OSTypes.WINDOWS || os == OSTypes.MAC) return true
        return !environment["DISPLAY"].isNullOrEmpty() || !environment["WAYLAND_DISPLAY"].isNullOrEmpty()
    }

    fun available(environment: Map<String, String> = System.getenv()) = !Eros.disabled && environment[SWITCH] != "off" && display(PlatformInfo.OS, environment)

    /** Whether the window ends together with the client: a flatpak stops all its processes, an AppImage takes the files away. */
    val bound: Boolean get() = !System.getenv("APPIMAGE").isNullOrEmpty() || sandboxed
    internal val sandboxed: Boolean get() = File(SANDBOX).exists()

    /** Loads what [open] needs while there is memory. */
    fun prepare() {
        if (!available()) return
        Hangup.prepare()
        command(LIMIT_MS)
        WindowContent.crash(CrashActivity.UNKNOWN, true, "").write(OutputStream.nullOutputStream(), "")
        ProcessBuilder("").environment()
        Class.forName("java.lang.ProcessImpl")
        Class.forName(Opened::class.java.name)
        try {
            start(LIMIT_MS) { throw IOException() }
        } catch (_: IOException) {
        }
    }

    internal fun java(home: File, os: OSTypes): String {
        val folder = File(home, "bin")
        if (os != OSTypes.WINDOWS) return File(folder, "java").path
        return (File(folder, "javaw.exe").takeIf { it.isFile } ?: File(folder, "java.exe")).path // java.exe opens a console
    }

    internal fun command(limit: Long, os: OSTypes = PlatformInfo.OS, home: File = File(System.getProperty("java.home"))): List<String> {
        val command = mutableListOf(java(home, os), "-Xmx96m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-XX:-UsePerfData")
        command += "--enable-native-access=ALL-UNNAMED"
        if (os == OSTypes.MAC) {
            command += listOf("-Xdock:name=LibreBlock", "-Dapple.awt.application.name=LibreBlock")
            command += "-Dapple.awt.application.appearance=NSAppearanceNameDarkAqua"
        }
        System.getProperty("java.io.tmpdir")?.let { command += "-Djava.io.tmpdir=$it" }
        return command + listOf("-cp", System.getProperty("java.class.path"), "org.libreblock.gui.eros.window.ReportWindow", limit.toString())
    }

    /** Opens a window with [report], or with what is in the file of [content] when that is null; null when no window can be opened. Never throws. */
    fun open(content: WindowContent, report: String?): Opened? {
        try {
            if (!available()) return null
            val builder = ProcessBuilder(command(LIMIT_MS))
            // options for the client, a debugger's port for example, would only disturb the window
            Restart.VARIABLES.forEach(builder.environment()::remove)
            // whoever reads the output of the client waits for its end, not for that of the window
            builder.redirectOutput(if (bound) ProcessBuilder.Redirect.PIPE else ProcessBuilder.Redirect.DISCARD)
            builder.redirectError(ProcessBuilder.Redirect.DISCARD)
            if (!bound) Hangup.ignore() // the window stays when the terminal goes with the client, also before it can care for itself
            return launch(builder, content.copy(environment = Restart.VARIABLES.associateWith(System::getenv)), report, LIMIT_MS, bound)
        } catch (error: Throwable) {
            try {
                System.err.println("Can not open a window for the report: $error")
            } catch (_: Throwable) {
            }
            return null
        }
    }

    /** Starts the process of a window and gives it its input. It has [limit] milliseconds until its first picture, and is stopped when it hangs before. */
    internal fun launch(builder: ProcessBuilder, content: WindowContent, report: String?, limit: Long, follows: Boolean): Opened {
        val end = System.nanoTime() + limit * 1_000_000L
        val process = start(limit) { builder.start() } ?: throw TimeoutException("its process does not start")
        val opened = Opened(process, end, follows)
        if (!feed(process, content, report, end)) {
            opened.end()
            throw TimeoutException("its process does not read")
        }
        return opened
    }

    /** The process that [action] makes; null when it takes longer than [limit] milliseconds, and one that comes late is stopped. */
    internal fun start(limit: Long, action: () -> Process): Process? {
        val started = CompletableFuture<Process?>()
        Thread({
            try {
                val process = action()
                if (!started.complete(process)) process.destroyForcibly()
            } catch (error: Throwable) {
                started.completeExceptionally(error)
            }
        }, "Report window start").apply { isDaemon = true; start() }
        try {
            started.handle { _, _ -> }.get(limit, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            if (started.complete(null)) return null
        }
        if (started.isCompletedExceptionally) throw started.exceptionNow()
        return started.join()
    }

    private fun left(end: Long) = maxOf((end - System.nanoTime()) / 1_000_000L, 1L)

    /** Whether the text went over before [end], or the window is gone already: one that hangs must not hold the client. */
    private fun feed(process: Process, content: WindowContent, report: String?, end: Long): Boolean {
        val thread = Thread({
            try {
                content.write(process.outputStream, report)
            } catch (_: Throwable) { // the window is gone already
            }
        }, "Report window")
        thread.isDaemon = true
        thread.start()
        thread.join(left(end))
        return !thread.isAlive
    }

    /** The process of a window, which has until [end] for its first picture. A client that waits for the window follows what it says. */
    class Opened(val process: Process, private val end: Long, follows: Boolean) {
        private val shown = CountDownLatch(1)
        private val closed = CountDownLatch(1)
        @Volatile private var visible = false

        /** Whether the window is on the screen; only known to a client that follows it. */
        val open get() = visible && closed.count > 0L

        init {
            if (follows) Thread(::follow, "Report window end").apply { isDaemon = true; start() }
        }

        private fun follow() {
            try {
                process.inputStream.bufferedReader().forEachLine {
                    if (it == SHOWN) {
                        visible = true
                        shown.countDown()
                    } else if (it == CLOSED) closed.countDown()
                }
            } catch (_: Throwable) { // it ended
            }
            shown.countDown()
            closed.countDown()
        }

        /** Waits until the window is on the screen; false when it does not come. */
        fun shown(): Boolean {
            shown.await(left(end), TimeUnit.MILLISECONDS)
            return visible
        }

        /** Waits until the window is closed; its process may stay on, see [close]. */
        fun closed() = closed.await()

        fun end() {
            process.descendants().forEach(ProcessHandle::destroyForcibly) // it may have left the window to another one
            process.destroyForcibly()
        }
    }

    // region in the process of the window

    private fun say(word: String) {
        println(word)
        System.out.flush()
    }

    fun shown() = say(SHOWN)
    fun closed() = say(CLOSED)

    /**
     * The window is closed. Whether its process has to stay on unseen, as long as others may want the text that was [copied] from it: on Linux the
     * clipboard ends with its owner. Where the window ends with the client, the start script waits for that process.
     */
    fun close(content: WindowContent, copied: Boolean): Boolean {
        val script = Restart.script
        var stays = copied && PlatformInfo.OS == OSTypes.LINUX && (!content.bound || script != null)
        if (stays && content.bound) try {
            val pid = ProcessHandle.current().pid()
            File(script!!, CLIPBOARD).writeText("$pid ${Restart.started(pid)!!}\n") // another process may get the number later
        } catch (error: Throwable) { // nobody would wait
            error.printStackTrace()
            stays = false
        }
        closed()
        return stays
    }

    /** Ends the process of the window, also when the toolkit hangs as Java ends. */
    fun exit(): Nothing {
        try {
            Thread { Thread.sleep(EXIT_MS); Runtime.getRuntime().halt(0) }.apply { isDaemon = true; start() }
        } catch (_: Throwable) {
            Runtime.getRuntime().halt(0)
        }
        exitProcess(0)
    }

    // endregion
}
