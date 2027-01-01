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

import org.libreblock.client.crash.Restart
import org.libreblock.util.system.clipboard.X11Clipboard
import java.awt.Point
import java.awt.Rectangle
import java.awt.Robot
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.TimeUnit
import javax.tools.ToolProvider
import kotlin.test.assertEquals

/** A desktop of its own with a user, and with programs that only write down what they were asked to open. */
abstract class WindowDesktop(protected val folder: File) : AutoCloseable {
    private val opened = folder.resolve("opened.txt")

    /** Those that lead a program to this desktop. */
    abstract val variables: Map<String, String>

    init {
        folder.resolve("bin").mkdirs()
        program("xdg-open", "printf '%s|%s\\n' \"$*\" \"\${LIBGL_ALWAYS_SOFTWARE-}\" >> '${opened.path}'")
        program("xdg-mime", "echo some.desktop")
        folder.resolve("applications").mkdirs()
        folder.resolve("applications/some.desktop").writeText("[Desktop Entry]\nExec=xdg-open %u\n")
    }

    private fun program(name: String, script: String) = folder.resolve("bin/$name").apply { writeText("#!/bin/sh\n$script\n"); setExecutable(true) }

    /** From now on [main] is what starts in place of the client. */
    fun replaceClient(main: String) {
        val source = folder.resolve("client/LibreBlock.java")
        source.parentFile.mkdirs()
        source.writeText(
            """package org.libreblock; public class LibreBlock { public static void main(String[] arguments) throws Exception {
            Class.forName("$main").getMethod("main", String[].class).invoke(null, (Object) arguments); } }"""
        )
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-d", source.parent, source.path))
    }

    /** A Java process on this desktop; [prefix] starts it. */
    fun child(
        name: String,
        vararg arguments: String,
        options: List<String> = listOf("-Xmx256M"),
        variables: Map<String, String> = emptyMap(),
        errorFile: File? = null,
        prefix: (List<String>) -> List<String> = { it },
    ): Process {
        val path = listOf(folder.resolve("client").path, System.getProperty("java.class.path")).joinToString(File.pathSeparator)
        val java = File(System.getProperty("java.home"), "bin/java").path
        val temporary = "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}"
        val command = listOf(java, temporary) + options + listOf("--enable-native-access=ALL-UNNAMED", "-cp", path, name) + arguments
        return ProcessBuilder(prefix(command)).apply {
            if (errorFile == null) redirectErrorStream(true) else redirectError(errorFile)
            environment() -= setOf("DISPLAY", "WAYLAND_DISPLAY", WindowProcess.SWITCH, "APPIMAGE", "LIBGL_ALWAYS_SOFTWARE", Restart.SCRIPT, Restart.RESTARTED)
            environment() += "XDG_DATA_HOME" to folder.path
            environment() += "LC_ALL" to "C.UTF-8"
            environment() += "PATH" to "${folder.path}/bin:${System.getenv("PATH")}"
            environment() += this@WindowDesktop.variables
            environment() += variables
        }.start().also { if (name == ReportWindow::class.java.name) { window = it; errors = errorFile } }
    }

    /** The last window that was started here, unless a client did it */
    @Volatile
    protected var window: Process? = null
        private set

    /** Where the errors of [window] go, unless they are in its output */
    @Volatile
    private var errors: File? = null

    /** What [window] wrote so far, and what it does if it still runs. */
    protected fun state(): String {
        val window = window ?: return ""
        if (window.isAlive) {
            ProcessBuilder("kill", "-QUIT", "${window.pid()}").start().waitFor() // Java prints its threads then
            window.waitFor(2, TimeUnit.SECONDS)
        }
        val output = window.inputStream.let { it.readNBytes(it.available()).decodeToString() }
        return "${if (window.isAlive) "it runs" else "exit code ${window.exitValue()}"}:\n$output${errors?.readText() ?: ""}"
    }

    /** Does [steps], returns what they print. */
    abstract fun user(vararg steps: String): String

    /** The line the programs of the system wrote down, once there is one. */
    fun opened(seconds: Long = 10): String {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds)
        while (!opened.exists() || !opened.readText().endsWith('\n')) {
            check(System.nanoTime() < end) { "nothing was opened" }
            Thread.sleep(20)
        }
        return opened.readText().trim().also { opened.delete() }
    }

    abstract fun clipboard(): String

    companion object {
        /** Where to click for the button [index] of the row at the bottom: the lowest line with their colour is under their texts. */
        fun button(image: BufferedImage, index: Int): Point {
            val colour = ReportPanel.BUTTON.rgb and 0xFFFFFF
            fun inside(x: Int, y: Int) = image.getRGB(x, y) and 0xFFFFFF == colour
            // a line that is one pixel wide belongs to the ring of a scaled one
            fun buttons(y: Int) = (1 until image.width - 5).filter { x -> !inside(x - 1, y) && (x..x + 4).all { inside(it, y) } }
            val y = (image.height - 1 downTo 0).first { buttons(it).isNotEmpty() }
            return Point(buttons(y - 4)[index] + 10, y - 5) // the ring of the one with the keyboard is thicker
        }
    }
}

/** An X server, with a [Robot] as the user. */
class WindowDisplay(folder: File) : WindowDesktop(folder) {
    private val server: Process
    val display: String

    init {
        val command = listOf("Xvfb", "-displayfd", "1", "-screen", "0", "800x640x24", "-nolisten", "tcp", "-noreset")
        server = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        display = ":${server.inputStream.bufferedReader().readLine()}"
    }

    override val variables get() = mapOf("DISPLAY" to display)

    /** Runs [steps] of [WindowUser], returns what it says. */
    override fun user(vararg steps: String): String {
        val user = child(WindowUser::class.java.name, *steps)
        val output = user.inputStream.bufferedReader().readText()
        assertEquals(0, user.waitFor(), output)
        return output.trim()
    }

    override fun clipboard() = X11Clipboard.read(display) ?: ""

    override fun close() {
        server.destroy()
        server.waitFor()
    }

    companion object {
        val available get() = System.getenv("PATH").orEmpty().split(File.pathSeparator).any { File(it, "Xvfb").canExecute() }
    }
}

object WindowUser {
    private val robot = Robot()
    private val screen = Rectangle(0, 0, 800, 640)

    private fun type(vararg keys: Int) {
        for (key in keys) robot.keyPress(key)
        for (key in keys.reversed()) robot.keyRelease(key)
    }

    private fun click() {
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
    }

    private fun BufferedImage.background(x: Int, y: Int) = getRGB(x, y) and 0xFFFFFF == ReportPanel.BACKGROUND.rgb and 0xFFFFFF

    /** Where the window is; null without one. */
    private fun window(): Rectangle? {
        val image = robot.createScreenCapture(screen)
        val points = (0 until screen.height).flatMap { y ->
            val line = (0 until screen.width).filter { x -> image.background(x, y) }
            listOfNotNull(line.firstOrNull(), line.lastOrNull()).map { Point(it, y) }
        }
        if (points.isEmpty()) return null
        val left = points.minOf { it.x }
        val top = points.minOf { it.y }
        return Rectangle(left, top, points.maxOf { it.x } - left + 1, points.maxOf { it.y } - top + 1)
    }

    private fun button(index: Int) {
        window()?.let { robot.mouseMove(it.x + it.width / 2, it.y + 8) } // the one under the mouse has another colour
        robot.delay(300)
        val target = WindowDesktop.button(robot.createScreenCapture(screen), index)
        robot.mouseMove(target.x, target.y)
        click()
    }

    @JvmStatic
    fun main(steps: Array<String>) {
        robot.autoDelay = 50
        for (step in steps) when (val name = step.substringBefore(':')) {
            "wait" -> {
                val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(step.substringAfter(':', "30").toLong())
                var window = window()
                while (window == null) {
                    check(System.nanoTime() < end) { "no window" }
                    window = window()
                }
                var before: List<Int>? = null
                while (true) { // painted whole
                    robot.delay(500)
                    val now = robot.createScreenCapture(screen).let { it.getRGB(0, 0, it.width, it.height, null, 0, it.width).toList() }
                    if (now == before) break
                    before = now
                    check(System.nanoTime() < end) { "the window does not rest" }
                }
                window = window()!!
                robot.mouseMove(window.x + window.width / 2, window.y + 8) // the keyboard goes to the window below without a window manager
            }
            "gone" -> {
                val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
                while (window() != null) check(System.nanoTime() < end) { "the window is still there" }
            }
            "enter" -> type(KeyEvent.VK_ENTER)
            "escape" -> type(KeyEvent.VK_ESCAPE)
            "tab" -> type(KeyEvent.VK_TAB)
            "back" -> repeat(step.substringAfter(':').toInt()) { type(KeyEvent.VK_SHIFT, KeyEvent.VK_TAB) }
            "all" -> type(KeyEvent.VK_CONTROL, KeyEvent.VK_A)
            "copy" -> type(KeyEvent.VK_CONTROL, KeyEvent.VK_C)
            // another program takes the clipboard, `silent` never says what is in it
            "take" -> {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(object : StringSelection("other") {
                    override fun getTransferData(flavor: DataFlavor): Any = if (step.endsWith(":silent")) Thread.sleep(60_000) else super.getTransferData(flavor)
                }, null)
                robot.delay(4000)
            }
            "pause" -> robot.delay(400)
            "button" -> button(step.substringAfter(':').toInt())
            "size" -> println(window()?.let { "${it.width}x${it.height}" })
            "drag" -> {
                robot.mouseMove(100, 300)
                click()
                robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
                robot.mouseMove(150, 380)
                robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
            }
            else -> error(name)
        }
    }
}
