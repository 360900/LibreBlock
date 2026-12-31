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
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.crash.CrashActivity
import org.libreblock.client.crash.Restart
import org.libreblock.gui.eros.crash.CrashReportState
import java.awt.Container
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.swing.AbstractButton
import javax.swing.JTextArea
import javax.swing.text.DefaultEditorKit
import kotlin.concurrent.thread
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowProcessTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `texts survive the way to the window`() {
        val arguments = listOf("--home", "/ü \"x\"", "", "--home")
        val restart = Restart(12, 34L, listOf("-Da=b c", "-Xmx1G", "-Xmx1G"), arguments, listOf("/dev/pts/1", "", "/a b"))
        val environment = mapOf("A" to "b=c d", "B" to null, "C" to "")
        val file = dir.resolve("ü ser.txt").apply { writeText("saved ä") }
        val content = WindowContent("a=b \"c\" %1 \\", "日本 ä\nsecond line", file.path, "~/ü ser.txt", restart, true, environment)
        assertEquals(content to "\n\nreport 日本", pass(content, "\n\nreport 日本"))
        assertEquals(content to "saved ä", pass(content, null))
        assertEquals(WindowContent("header") to "", pass(WindowContent("header"), ""))
        assertTrue("can not be read" in pass(content.copy(file = "$file.gone"), null).second)
    }

    private fun pass(content: WindowContent, report: String?): Pair<WindowContent, String> {
        val stream = ByteArrayOutputStream()
        content.write(stream, report)
        return WindowContent.read(stream.toByteArray().inputStream())
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `a start that hangs is given up, and its process stopped when it comes`() {
        val late = CompletableFuture<Process>()
        assertNull(WindowProcess.start(100) {
            Thread.sleep(400)
            ProcessBuilder("sleep", "60").start().also(late::complete)
        })
        assertTrue(late.get(10, TimeUnit.SECONDS).waitFor(10, TimeUnit.SECONDS))
        assertFailsWith<IOException> { WindowProcess.start(1000) { throw IOException("no memory") } }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `a window that does not read its input is ended in time`() {
        val builder = ProcessBuilder("sleep", "60")
        val start = System.nanoTime()
        val before = ProcessHandle.current().children().toList().toSet()
        assertFailsWith<TimeoutException> { WindowProcess.launch(builder, WindowContent("header"), "report ".repeat(100_000), 1000, follows = false) }
        assertTrue(System.nanoTime() - start in 900_000_000L..5_000_000_000L)
        for (process in ProcessHandle.current().children().toList() - before) process.onExit().get(5, TimeUnit.SECONDS)
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `the client learns whether the window came and when it closed`() {
        fun opened(limit: Long, vararg command: String) =
            WindowProcess.Opened(ProcessBuilder(*command).start(), System.nanoTime() + limit * 1_000_000L, follows = true)
        val good = opened(10_000, "sh", "-c", "echo noise; echo shown; echo closed; sleep 60")
        assertTrue(good.shown())
        good.closed() // the process goes on
        good.end()
        val failed = opened(10_000, "false")
        assertFalse(failed.shown())
        failed.closed()
        val hanging = opened(200, "sleep", "60")
        assertFalse(hanging.shown())
        hanging.end()
        hanging.closed()
    }

    @Test
    fun `there is a window where there is a display`() {
        assertFalse(WindowProcess.display(OSTypes.LINUX, emptyMap()))
        assertFalse(WindowProcess.display(OSTypes.LINUX, mapOf("DISPLAY" to "")))
        assertTrue(WindowProcess.display(OSTypes.LINUX, mapOf("DISPLAY" to ":0")))
        assertTrue(WindowProcess.display(OSTypes.LINUX, mapOf("WAYLAND_DISPLAY" to "wayland-0")))
        assertTrue(WindowProcess.display(OSTypes.WINDOWS, emptyMap()))
        assertTrue(WindowProcess.display(OSTypes.MAC, emptyMap()))
        assertFalse(WindowProcess.available(mapOf("DISPLAY" to ":0", WindowProcess.SWITCH to "off")))
    }

    @Test
    fun `windows opens no console`() {
        val bin = dir.resolve("bin").apply { mkdirs() }
        assertEquals(File(bin, "java.exe").path, WindowProcess.command(1, OSTypes.WINDOWS, dir).first())
        File(bin, "javaw.exe").createNewFile()
        assertEquals(File(bin, "javaw.exe").path, WindowProcess.command(1, OSTypes.WINDOWS, dir).first())
    }

    @Test
    fun `the window shows the start of a long report, the button copies all of it`() {
        assertEquals("text", ReportWindow.preview("text", null))
        val report = "a".repeat(ReportWindow.PREVIEW - 1) + "😀" + "end"
        val panel = panel(WindowContent("header", file = "file"), report)
        assertEquals("a".repeat(ReportWindow.PREVIEW - 1) + "\n\n[cut here, \"Copy report\" and the file have all of it]", panel.details.text)
        panel.copy!!.doClick(0)
        assertEquals(report, copied)
    }

    @Test
    fun `a zero does not end the copy`() {
        val panel = panel(WindowContent("header"), "a\u0000b")
        panel.copy!!.doClick(0)
        assertEquals("a\u2400b", copied)
        panel.details.selectAll()
        panel.copySelection()
        assertEquals("a\u2400b", copied)
    }

    @Test
    fun `a copy that fails is told, by the button and the keyboard`() {
        for (way in listOf<(ReportPanel) -> Unit>(
            { it.copy!!.doClick(0) },
            { it.details.actionMap.get(DefaultEditorKit.copyAction).actionPerformed(null) }, // Swing
            ReportPanel::copySelection, // GLFW
        )) {
            val panel = panel(WindowContent("header"))
            panel.details.selectAll()
            refusal = "it is locked"
            way(panel)
            assertEquals("The report can not be copied: it is locked", panel.status.text)
        }
    }

    @Test
    fun `text grows with the resolution of the desktop`() {
        assertEquals(1.0f, SwingReportWindow.fontScale(null, 1.0))
        assertEquals(1.0f, SwingReportWindow.fontScale(96 * 1024, 1.0))
        assertEquals(2.0f, SwingReportWindow.fontScale(192 * 1024, 1.0))
        assertEquals(1.0f, SwingReportWindow.fontScale(192 * 1024, 2.0))
    }

    @Test
    fun `only one of many crashes at once reports`() {
        val crashed = CrashReportState::class.java.getDeclaredField("crashed").apply { isAccessible = true }
        val before = CrashReportState.crashed
        try {
            repeat(200) {
                crashed.set(null, false)
                val first = java.util.concurrent.atomic.AtomicInteger()
                val start = java.util.concurrent.CountDownLatch(1)
                val threads = List(4) { thread { start.await(); if (CrashReportState.begin()) first.incrementAndGet() } }
                start.countDown()
                threads.forEach { it.join() }
                assertEquals(1, first.get())
            }
        } finally {
            crashed.set(null, before)
        }
    }

    @Test
    fun `wrapped text has room for all of its lines after a resize`() {
        val panel = panel(WindowContent("word ".repeat(40), "text ".repeat(60)))
        val texts = (panel.getComponent(0) as Container).components.filterIsInstance<JTextArea>()
        assertEquals(3, texts.size)
        for (width in listOf(800, 480, 1300)) {
            panel.setSize(width, 640)
            ReportPanel.layout(panel)
            for (text in texts) assertEquals(text.preferredSize.height, text.height, "$width wide")
        }
    }

    @Test
    fun `the details are closed at first and close again`() {
        val panel = panel(WindowContent("header"))
        assertEquals("Show details", panel.toggle.text)
        assertFalse(panel.scroll.isVisible)
        assertFalse(panel.details in panel.stops)
        val closed = panel.wanted()
        panel.toggle.doClick(0)
        assertEquals("Hide details", panel.toggle.text)
        assertTrue(panel.scroll.isVisible)
        assertTrue(panel.details in panel.stops)
        assertTrue(panel.wanted().height > closed.height + 200)
        panel.toggle.doClick(0)
        assertEquals("Show details", panel.toggle.text)
        assertFalse(panel.scroll.isVisible)
        assertEquals(closed, panel.wanted())
        assertEquals(2, resized)
    }

    @Test
    fun `the first view has the sentences and the place of the report but not the report`() {
        val home = System.getProperty("user.home")
        val panel = panel(WindowContent.crash(CrashActivity.LOADING_WORLD, true, "$home/crash-reports/crash.txt"))
        val parts = (panel.getComponent(0) as Container).components.filter { it.isVisible }
        val shown = parts.mapNotNull { (it as? JTextArea)?.text ?: (it as? AbstractButton)?.text }
        val sentences = listOf("LibreBlock crashed while loading a world.", "It ran out of memory.")
        assertEquals(sentences + listOf("The report is saved here:", "~/crash-reports/crash.txt", "Show details"), shown)
    }

    private var resized = 0

    private var copied: String? = null
    private var refusal: String? = null
    private val system = WindowSystem(emptyMap(), emptyMap(), OSTypes.WINDOWS)

    private fun panel(content: WindowContent, report: String = "details") = ReportPanel(content, report, object : ReportWindow.Actions(content, system) {
        override fun copy(text: String) {
            refusal?.let { throw IllegalStateException(it) }
            copied = text
        }

        override fun close() = Unit
        override fun resize() {
            resized++
        }

        override fun later(action: () -> Unit) = action()
    })
}
