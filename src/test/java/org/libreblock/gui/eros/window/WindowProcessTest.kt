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
import org.libreblock.util.crash.ReportNames
import java.awt.Container
import java.awt.Dimension
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.swing.AbstractButton
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.text.DefaultEditorKit
import kotlin.concurrent.thread
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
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
        val content = WindowContent("a=b \"c\" %1 \\", "日本 ä\nsecond line", file.path, "~/ü ser.txt", restart, true, environment, "/home ü", ReportNames(setOf("a", "b=c"), setOf("日 本"), setOf("x:1")), false)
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

    private fun font(name: String) = dir.resolve(name).apply { mkdirs(); resolve("window.ttf").writeText("font") }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `a window that is ended leaves no font, and nothing else is touched`() {
        val own = font("libreblock-font-1 ü")
        val other = font("libreblock-font-12") // of another window
        val linked = font("linked")
        val link = Files.createSymbolicLink(dir.resolve("link").toPath(), linked.toPath())
        val shared = font("shared").apply { resolve("other.txt").writeText("other") }
        val target = dir.resolve("target").apply { writeText("target") }
        Files.createSymbolicLink(own.resolve("fontconfig.properties").toPath(), target.toPath())
        val said = listOf(own.path, link.toString(), shared.path).joinToString("; ") { "echo 'font=${URLEncoder.encode(it, StandardCharsets.UTF_8)}'" }
        val heard = CopyOnWriteArrayList<Path>()
        val command = ProcessBuilder("sh", "-c", "sleep 60 & $said; echo ready; wait") // the second process stands for another kind of window
        val window = WindowProcess.Opened(command.start(), System.nanoTime() + 10_000_000_000L, follows = true, font = heard::add)
        val processes = mutableListOf<ProcessHandle>()
        try {
            assertTrue(window.shown())
            assertFalse(window.drawn)
            processes += window.process.descendants().toList()
            assertEquals(1, processes.size)
            window.end()
            assertFalse(window.process.isAlive || processes.single().isAlive)
        } finally {
            (processes + window.process.toHandle()).forEach(ProcessHandle::destroyForcibly)
        }
        assertEquals(listOf(own.toPath(), link, shared.toPath()), heard)
        assertFalse(own.exists())
        assertEquals("target", target.readText())
        for (folder in listOf(other, linked)) assertEquals(listOf("window.ttf"), folder.list()!!.toList())
        assertEquals(listOf("other.txt"), shared.list()!!.toList())
        assertTrue(Files.isSymbolicLink(link))
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    fun `the end of the error output is told when a window never came`() {
        fun told(script: String): List<String> {
            val told = CopyOnWriteArrayList<String>()
            val window = WindowProcess.Opened(ProcessBuilder("sh", "-c", script).start(), System.nanoTime() + 10_000_000_000L, follows = true, failed = told::add)
            window.shown()
            assertEquals(window.process.waitFor(), window.exited())
            return told
        }
        assertEquals(listOf("The window for the report ended with code 3 before it was there:\nno display"), told("echo no display >&2; exit 3"))
        assertEquals(listOf("The window for the report ended with code 0 before it was there"), told("exit 0"))
        assertEquals(emptyList(), told("echo ready; echo later >&2; exit 1"))
        val long = told("i=0; while [ \$i -lt 2000 ]; do echo \"line \$i of a library that says too much\" >&2; i=\$((i+1)); done; echo last >&2; exit 1").single()
        assertTrue(long.endsWith("\nlast") && "line 1999 " in long && "line 0 " !in long)
        assertTrue(long.length < WindowProcess.ERRORS + 100, "${long.length}")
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
            { it.copySelection() }, // GLFW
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
        val parts = (panel.getComponent(0) as Container).components.filter { it.isVisible }.flatMap { if (it is JPanel) it.components.toList() else listOf(it) }
        val shown = parts.mapNotNull { (it as? JTextArea)?.text ?: (it as? AbstractButton)?.text }
        val sentences = listOf("LibreBlock crashed while loading a world.", "It ran out of memory.")
        assertEquals(sentences + listOf("The report is saved here:", "~/crash-reports/crash.txt", "Show details"), shown)
    }

    @Test
    fun `without a report the window only tells why the client does not start`() {
        val restart = Restart(1, null, emptyList(), emptyList())
        val content = WindowContent(CrashActivity.NO_WINDOW.sentence, restart = restart, names = ReportNames(setOf("Tester")), reported = false)
        val panel = panel(content, "Can not open a window for Tester")
        val shown = (panel.getComponent(0) as Container).components.mapNotNull { (it as? JTextArea)?.text }
        assertEquals(listOf("LibreBlock could not open the game window, because no graphics driver works."), shown)
        assertEquals(listOf("Show details", "Restart", "Exit"), panel.stops.map { (it as AbstractButton).text })
        assertEquals("Can not open a window for <player>", panel.details.text)
        assertEquals(listOf("Restart", "Exit"), panel(content, "").stops.map { (it as AbstractButton).text })
    }

    @Test
    fun `no button is the first one`() {
        val panel = panel(WindowContent("header"))
        val policy = panel.focusTraversalPolicy
        assertSame(panel, policy.getDefaultComponent(panel))
        assertFalse(panel in panel.stops)
        assertSame(panel.toggle, policy.getComponentAfter(panel, panel))
        assertSame(panel.close, policy.getComponentBefore(panel, panel))
    }

    @Test
    fun `without a browser, or one that fails, report shows the address to copy`() {
        val nothing = WindowSystem(emptyMap(), mapOf("PATH" to ""), OSTypes.LINUX)
        for (system in listOf(nothing, null)) {
            val panel = panel(WindowContent("header"), system = system ?: this.system, opens = false)
            assertFalse(panel.address in panel.stops)
            panel.issue!!.doClick(0)
            assertEquals("details", copied)
            assertEquals("The report is in the clipboard: paste it into a new issue at this address:", panel.status.text)
            assertTrue(panel.address.isVisible && panel.address in panel.stops)
            assertEquals("https://github.com/360900/LibreBlock/issues/new", panel.address.text)
            panel.address.selectAll()
            panel.copySelection(panel.address)
            assertEquals(panel.address.text, copied)
        }
    }

    @Test
    fun `neither what is shown nor what is given out has names`() {
        val report = "Account: Tester\n/worlds/My World/level.dat\nplay.Tester.net"
        val names = ReportNames(setOf("Tester"), setOf("My World"), setOf("play.Tester.net"))
        val panel = panel(WindowContent("header", names = names), report)
        val hidden = "Account: <player>\n/worlds/<world>/level.dat\nplay.Tester.net"
        assertEquals(hidden, panel.details.text)
        panel.details.selectAll()
        for (way in listOf<() -> Unit>({ panel.copy!!.doClick(0) }, { panel.issue!!.doClick(0) }, { panel.copySelection() })) {
            copied = null
            way()
            assertEquals(hidden, copied)
        }
        panel.details.select(9, 13) // no part of a name either
        panel.copySelection()
        assertEquals("<pla", copied)
    }

    /** The line in memory of a player stays, a world with its name does not. */
    @Test
    fun `a world named like the line in memory is hidden`() {
        for (name in listOf("Technoblade never dies", "Technoblade")) {
            val report = "// Technoblade never dies\nTime: now\n/worlds/$name/level.dat\nWorld: $name\n$name joined"
            val panel = panel(WindowContent("header", names = ReportNames(worlds = setOf(name))), report)
            val hidden = "// Technoblade never dies\nTime: now\n/worlds/<world>/level.dat\nWorld: <world>\n<world> joined"
            assertEquals(hidden, panel.details.text)
            panel.copy!!.doClick(0)
            assertEquals(hidden, copied)
        }
    }

    @Test
    fun `all buttons are there on a narrow screen with large text`() {
        val content = WindowContent(CrashActivity.MENU.sentence, file = "/crash.txt", restart = Restart(1, null, emptyList(), emptyList()))
        for (language in listOf("en_us", "de_de", "he_il")) {
            val panel = panel(content, texts = texts(language), scale = 2.0f)
            val buttons = listOfNotNull(panel.copy, panel.folder, panel.issue, panel.restart, panel.close)
            assertEquals(5, buttons.size)
            assertTrue(panel.least().width > 800)
            panel.space = Dimension(800, 600)
            assertEquals(800, panel.wanted().width)
            panel.size = panel.wanted()
            ReportPanel.layout(panel)
            val places = buttons.map { SwingUtilities.convertRectangle(it.parent, it.bounds, panel) }
            for ((index, place) in places.withIndex()) {
                assertTrue(panel.bounds.contains(place), "$language: $place in ${panel.bounds}")
                assertTrue(place.width >= buttons[index].preferredSize.width, "$language: $place")
                for (other in places.drop(index + 1)) assertFalse(place.intersects(other), "$language: $place and $other")
            }
        }
    }

    @Test
    fun `a language from right to left turns the window, but not the report`() {
        val panel = panel(WindowContent(CrashActivity.MENU.sentence, file = "/crash.txt"), texts = texts("he_il"))
        panel.setSize(700, 400)
        ReportPanel.layout(panel)
        assertTrue(panel.close.x < panel.copy!!.x)
        assertTrue(SwingUtilities.convertPoint(panel.toggle, 0, 0, panel).x > 350) // begins where the texts do
        assertFalse(panel.toggle.componentOrientation.isLeftToRight)
        assertTrue(panel.details.componentOrientation.isLeftToRight)
        assertEquals(texts("he_il")["crash.exit"], panel.close.text)
    }

    @Test
    fun `the buttons fit on a small screen in every language`() {
        val restart = Restart(1, null, emptyList(), emptyList())
        for (code in WindowTextsTest.codes()) {
            val panel = panel(WindowContent(CrashActivity.MENU.sentence, file = "/crash.txt", restart = restart), texts = texts(code))
            assertTrue(panel.least().width <= 1000, "$code: ${panel.least()}")
        }
    }

    private fun texts(code: String) = WindowTextsTest.of(code, dir)

    private var resized = 0

    private var copied: String? = null
    private var refusal: String? = null
    private val system = WindowSystem(emptyMap(), emptyMap(), OSTypes.WINDOWS)

    private fun panel(
        content: WindowContent,
        report: String = "details",
        system: WindowSystem = this.system,
        opens: Boolean = true,
        texts: WindowTexts = WindowTexts.ENGLISH,
        scale: Float = 1.0f,
    ) = ReportPanel(content, report, object : ReportWindow.Actions(content, system) {
        override fun open(target: String, failed: () -> Unit) {
            if (!opens) failed()
        }

        override fun copy(text: String) {
            refusal?.let { throw IllegalStateException(it) }
            copied = text
        }

        override fun close() = Unit
        override fun resize() {
            resized++
        }

        override fun later(action: () -> Unit) = action()
    }, scale, texts)
}
