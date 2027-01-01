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
import org.libreblock.util.crash.ReportNames
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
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
    /** The system has the first picture, but did not say in time that it drew it: the window may be on another desktop. */
    private const val READY = "ready"
    private const val SHOWN = "shown"
    private const val CLOSED = "closed"
    /** The original terminal descriptors were looked up while the client still had them. */
    private const val TERMINALS = "terminals"
    /** With the folder of the font it made */
    private const val FONT = "font="

    /** The file for the start script with the number and the start time of a process that holds a copied report. */
    private const val CLIPBOARD = "clipboard"

    /** All a window has until its first picture is on the screen: for the start of its process, its input and a second kind of window. */
    const val LIMIT_MS = 18_000L
    private const val PIN_MS = 3_000L
    private const val EXIT_MS = 2_000L

    /** How long whoever ends a window waits for its process to go, and for what it leaves behind. */
    const val GONE_MS = 1_000L

    /** The most bytes of its error output that are kept, from the end. */
    const val ERRORS = 16 * 1024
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
        WindowContent.crash(CrashActivity.UNKNOWN, true, "") { ReportNames(setOf(""), setOf(""), setOf("")) }.write(OutputStream.nullOutputStream(), "")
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
            // both outputs stay pipes of their own: whoever reads that of the client waits for its end, not for that of the window
            Hangup.ignore() // the window stays when the terminal goes, also before it can care for itself
            val opened = launch(builder, content.copy(environment = Restart.VARIABLES.associateWith(System::getenv)), report, LIMIT_MS, follows = true, failed = ::failed)
            if (content.restart?.hasTerminals == true) opened.awaitTerminals()
            return opened
        } catch (error: Throwable) {
            try {
                System.err.println("Can not open a window for the report: $error")
            } catch (_: Throwable) {
            }
            return null
        }
    }

    /** Nobody else would hear why there is no window. */
    private fun failed(message: String) {
        try {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { message }
        } catch (_: Throwable) {
            System.err.println(message)
        }
    }

    /**
     * Starts the process of a window and gives it its input. It has [limit] milliseconds until its first picture, and is stopped when it hangs before.
     * [font] gets the folder of the font it makes, [failed] why it ended without a window.
     */
    internal fun launch(
        builder: ProcessBuilder,
        content: WindowContent,
        report: String?,
        limit: Long,
        follows: Boolean,
        font: (Path) -> Unit = {},
        failed: (String) -> Unit = {},
    ): Opened {
        val end = System.nanoTime() + limit * 1_000_000L
        val process = start(limit) { builder.start() } ?: throw TimeoutException("its process does not start")
        val opened = Opened(process, end, follows, font, failed)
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

    /** The milliseconds until [end], at least one. */
    fun left(end: Long) = maxOf((end - System.nanoTime()) / 1_000_000L, 1L)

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

    /** The process of a window, which has until [end] for its first picture. Its starter follows what it says, and deletes the fonts it leaves. */
    class Opened(val process: Process, private val end: Long, follows: Boolean, private val font: (Path) -> Unit = {}, private val failed: (String) -> Unit = {}) {
        private val shown = CountDownLatch(1)
        private val settled = CountDownLatch(1)
        private val closed = CompletableFuture<Unit>()
        private val terminals = CountDownLatch(1)
        private val gone = CountDownLatch(1)
        @Volatile private var visible = false

        /** Whether the system said that it drew the window */
        @Volatile var drawn = false
            private set
        private val fonts = CopyOnWriteArrayList<Path>()

        /** Those that [end] ended */
        @Volatile private var ended = emptyList<ProcessHandle>()
        private val errors = ByteArrayOutputStream()
        private val listener = if (follows) thread("Report window errors", ::listen) else null

        /** Whether the window is there; only known to a client that follows it. */
        val open get() = visible && !closed.isDone

        init {
            if (!follows || thread("Report window end", ::follow) == null) gone.countDown()
        }

        /** Null when the system has none left: the window may still come. */
        private fun thread(name: String, action: () -> Unit) = try {
            Thread(action, name).apply { isDaemon = true; start() }
        } catch (_: Throwable) {
            null
        }

        /** The process would wait if nobody read them. */
        private fun listen() {
            try {
                val buffer = ByteArray(4096)
                while (true) {
                    val count = process.errorStream.read(buffer)
                    if (count < 0) break
                    synchronized(errors) {
                        errors.write(buffer, 0, count)
                        if (errors.size() > 2 * ERRORS) trim()
                    }
                }
            } catch (_: Throwable) { // it ended
            }
        }

        private fun trim() {
            val bytes = errors.toByteArray()
            errors.reset()
            errors.write(bytes, maxOf(bytes.size - ERRORS, 0), minOf(bytes.size, ERRORS))
        }

        private fun follow() {
            try {
                process.inputStream.bufferedReader().forEachLine {
                    if (it == READY || it == SHOWN) {
                        if (it == SHOWN) drawn = true
                        visible = true
                        shown.countDown()
                        if (drawn) settled.countDown()
                    } else if (it == CLOSED) {
                        closed.complete(Unit)
                        settled.countDown()
                    } else if (it == TERMINALS) {
                        terminals.countDown()
                    } else if (it.startsWith(FONT)) Path.of(URLDecoder.decode(it.removePrefix(FONT), StandardCharsets.UTF_8)).let { folder -> fonts.add(folder); font(folder) }
                }
            } catch (_: Throwable) { // it ended
            }
            for (latch in listOf(shown, settled, terminals)) latch.countDown()
            closed.complete(Unit)
            try {
                val code = process.waitFor()
                if (!visible) tell(code)
                for (process in ended) process.onExit().join()
                fonts.forEach(WindowFont::delete)
            } catch (_: Throwable) {
            }
            gone.countDown()
        }

        private fun tell(code: Int) {
            listener?.join(GONE_MS / 2) // another process may still have its error output
            val text = synchronized(errors) {
                trim()
                errors.toString(StandardCharsets.UTF_8).trim()
            }
            failed("The window for the report ended with code $code before it was there" + if (text.isEmpty()) "" else ":\n$text")
        }

        /** Waits until the window is there, if only on another desktop; false when it does not come. */
        fun shown(): Boolean {
            shown.await(left(end), TimeUnit.MILLISECONDS)
            return visible
        }

        /** Waits until the window that is there was also [drawn], or is closed without that. */
        fun settled() = settled.await()

        /** The client can exit as soon as the window knows its terminals, even if the desktop takes longer to show it. */
        internal fun awaitTerminals() {
            try {
                terminals.await(minOf(PIN_MS, left(end)), TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }

        /** Waits until the window is closed; its process may stay on, see [close]. */
        fun closed() { closed.get() }

        /** Allows a held rendering thread to leave when it is told to stop. */
        internal fun closed(until: CompletableFuture<Unit>) { CompletableFuture.anyOf(closed, until).get() }

        /** Waits until the process ended, and for a moment until the fonts it left are deleted; returns its exit code. */
        fun exited(): Int {
            val code = process.waitFor()
            gone.await(GONE_MS, TimeUnit.MILLISECONDS)
            return code
        }

        /**
         * Ends the process, with the one it may have left the window to. The fonts they named go once both are gone; this waits for that, but no longer
         * than [GONE_MS].
         */
        fun end() {
            ended = listOf(process.toHandle()) + process.descendants().toList()
            ended.forEach(ProcessHandle::destroyForcibly)
            gone.await(GONE_MS, TimeUnit.MILLISECONDS)
        }
    }

    // region in the process of the window

    private fun say(word: String) {
        println(word)
        System.out.flush()
    }

    fun ready() = say(READY)
    fun shown() = say(SHOWN)
    fun font(folder: Path) = say(FONT + URLEncoder.encode(folder.toString(), StandardCharsets.UTF_8))
    fun closed() = say(CLOSED)
    internal fun terminalsPinned() = say(TERMINALS)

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
            WindowFont.delete()
            Runtime.getRuntime().halt(0)
        }
        exitProcess(0) // the font goes with it
    }

    // endregion
}
