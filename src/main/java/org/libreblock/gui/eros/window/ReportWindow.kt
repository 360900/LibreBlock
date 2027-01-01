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

import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.client.crash.Hangup
import org.libreblock.client.crash.Restart
import org.libreblock.util.crash.ReportPrivacy
import org.libreblock.util.system.DesktopAPI
import java.awt.GraphicsEnvironment
import java.awt.Toolkit
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.LockSupport

/**
 * The process of a report window, see [WindowProcess].
 * Java's desktop classes only know X11 on Linux; in a session with Wayland alone GLFW shows the same content.
 */
object ReportWindow {
    /** The letters the window shows at most: laying out more takes seconds. The copy and the file have all of it. */
    const val PREVIEW = 128 * 1024

    /** What the buttons and links do. */
    abstract class Actions(private val content: WindowContent, val system: WindowSystem = WindowSystem(content.environment)) {
        /** Whether texts can be copied */
        open val clipboard: Boolean get() = true

        /** Throws when that does not work. */
        abstract fun copy(text: String)
        abstract fun close()

        /** The panel wants another size, since its details were opened or closed. */
        abstract fun resize()

        /** Runs [action] on the thread of the window. */
        protected abstract fun later(action: () -> Unit)

        open fun open(target: String, failed: () -> Unit) = system.open(target) { later(failed) }

        /** Starts the client again when it has ended, then closes the window. Where that is left to the start script, one file asks for one start. */
        open fun restart(failed: (Throwable) -> Unit) {
            val restart = content.restart ?: return
            Thread({
                try {
                    if (content.bound) File(Restart.script, Restart.REQUEST).createNewFile() else system.restart(restart)
                    later { close() }
                } catch (error: Throwable) {
                    later { failed(error) }
                }
            }, "Restart").apply { isDaemon = true; start() }
        }
    }

    /** How long Swing may take of the time a window has, where there is another kind left to try. */
    private const val NEXT_MS = 5_000L

    /** False once the window is on the screen, or was given up. */
    private val waiting = AtomicBoolean(true)

    @Volatile
    private var shown = false

    /** The client this window is for */
    @Volatile
    private var client: Restart? = null

    /** The first argument is the time in milliseconds that this window has until it is on the screen. */
    @JvmStatic
    fun main(arguments: Array<String>) {
        Hangup.survive()
        val limit = arguments[0].toLong()
        val end = System.nanoTime() + limit * 1_000_000L
        try {
            limit(maxOf(limit - WindowFont.DELETE_MS, limit / 2), null) // the rest is for what has to be done then
            val (received, report) = WindowContent.read(System.`in`)
            val content = received.copy(restart = received.restart?.pinTerminals())
            if (received.restart?.hasTerminals == true) WindowProcess.terminalsPinned()
            client = content.restart
            show(known(content), report, end)
        } catch (error: Throwable) {
            fail(error, null)
        }
    }

    /** With the folders of all worlds, which the client may not have listed. */
    private fun known(content: WindowContent): WindowContent {
        val folders = content.home?.let { File(it, "singleplayer/worlds").list() } ?: return content
        return content.copy(names = content.names.copy(worlds = content.names.worlds + folders))
    }

    /** The window is there, and also on the screen where it was [drawn]; false when it was given up before, and there is another one. */
    fun shown(drawn: Boolean = true): Boolean {
        if (!waiting.compareAndSet(true, false)) return false
        shown = true
        if (drawn) WindowProcess.shown() else WindowProcess.ready()
        return true
    }

    /** Gives the window up when it is not there after [milliseconds]. */
    private fun limit(milliseconds: Long, next: (() -> Int)?) = Thread({
        Thread.sleep(milliseconds)
        if (waiting.compareAndSet(true, false)) end(TimeoutException("The window does not come"), next)
    }, "Window limit").start() // no daemon: it may have to stay for the next window

    private fun fail(error: Throwable, next: (() -> Int)?) {
        if (waiting.compareAndSet(true, false)) end(error, next)
        if (shown) end(error, null)
        while (true) LockSupport.park() // it was given up, and another thread is at it
    }

    /** Leaves it to the [next] kind of window, if there is one, then ends this process without waiting for a toolkit that may hang. */
    private fun end(error: Throwable, next: (() -> Int)?) {
        var code = WindowProcess.FAILED
        try {
            val font = WindowFont.discard() // nothing runs when the process is halted
            error.printStackTrace()
            if (next != null) code = next()
            val end = System.nanoTime() + WindowFont.DELETE_MS * 1_000_000L
            if (next == null) tell(error, end)
            WindowFont.await(font, WindowProcess.left(end))
        } finally {
            Runtime.getRuntime().halt(code)
        }
    }

    /** The client that reads the errors may have ended already. Then they go where its own went, if that is a terminal or a file. */
    private fun tell(error: Throwable, end: Long) {
        if (shown || !System.err.checkError()) return
        val file = client?.streams?.lastOrNull()?.let(Restart::target) ?: return
        val done = Thread({
            try {
                val text = ReportPrivacy.hide("The window for the crash report does not open: ${error.stackTraceToString()}").take(WindowProcess.ERRORS)
                FileOutputStream(file, true).use { it.write("$text\n".toByteArray()) }
            } catch (_: Throwable) { // the terminal is gone too
            }
        }, "Window errors")
        done.isDaemon = true // the terminal may be stopped
        done.start()
        done.join(WindowProcess.left(end))
    }

    fun preview(report: String, file: String?, texts: WindowTexts = WindowTexts.ENGLISH): String {
        if (report.length <= PREVIEW) return report
        val end = if (report[PREVIEW - 1].isHighSurrogate()) PREVIEW - 1 else PREVIEW
        return report.substring(0, end) + "\n\n" + texts[if (file == null) "crash.report.cut" else "crash.report.cut.file", texts["crash.copy"]]
    }

    private fun show(content: WindowContent, report: String, end: Long) {
        val wayland = !System.getenv("WAYLAND_DISPLAY").isNullOrEmpty()
        val alone = wayland && DesktopAPI.headless(PlatformInfo.OS, System.getenv())
        val next = if (wayland && !alone) ({ again(content, report, end) }) else null
        if (next != null) limit(NEXT_MS, next)
        try {
            if (alone) {
                System.setProperty("java.awt.headless", "true")
                return GlfwReportWindow(content, report, texts(content, report), end).run()
            }
            if (GraphicsEnvironment.isHeadless()) throw IllegalStateException("There is no display")
            Toolkit.getDefaultToolkit()
            SwingReportWindow.open(content, report, texts(content, report))
        } catch (error: Throwable) {
            fail(error, next)
        }
    }

    /** Those in the language of the game, once the toolkit knows its fonts. */
    private fun texts(content: WindowContent, report: String): WindowTexts {
        val home = content.home?.let(::File)
        WindowFont.prepare {
            val chosen = WindowTexts.choose(home) { true }
            (chosen.all + WindowFont.ENGLISH + preview(report, content.file) + content.place.orEmpty()).joinToString("")
        }
        return WindowTexts.choose(home) { texts -> texts.all.all(WindowFont::displays) }
    }

    /**
     * The X server does not answer, but Wayland may: the toolkit can not be changed within a process. The new one gets the time that is left, and the
     * client hears it through this one.
     */
    private fun again(content: WindowContent, report: String, end: Long): Int {
        val limit = maxOf(WindowProcess.left(end) - WindowProcess.GONE_MS, 1L) // the rest is for ending it
        val builder = ProcessBuilder(WindowProcess.command(limit)).redirectError(ProcessBuilder.Redirect.INHERIT)
        builder.environment() -= "DISPLAY"
        val environment = content.environment + ("DISPLAY" to System.getenv("DISPLAY"))
        Hangup.ignore()
        val window = WindowProcess.launch(builder, content.copy(environment = environment), report, limit, follows = true, font = WindowProcess::font)
        if (!window.shown()) {
            window.end()
            return WindowProcess.FAILED
        }
        if (!window.drawn) WindowProcess.ready()
        window.settled()
        if (window.drawn) WindowProcess.shown()
        window.closed()
        WindowProcess.closed()
        return window.exited()
    }

    fun folder(file: String): String = File(file).absoluteFile.parent

    fun icon(size: String): ByteArray? {
        val name = "/assets/libreblock/textures/icons/window_icon$size.png"
        return ReportWindow::class.java.getResourceAsStream(name)?.use { it.readBytes() }
    }

    val ICONS = listOf("_16", "_32", "")
}
