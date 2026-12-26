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

package org.libreblock.client.crash

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugCrashHold
import org.libreblock.gui.rendering.system.base.GpuDeviceFeatures
import org.libreblock.gui.rendering.system.opengl.DriverDebugLog
import org.libreblock.gui.rendering.system.opengl.GlDebugMessages
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.window.SurfaceState
import java.io.File
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.concurrent.CompletionException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Part 1 of spec other/gaps-9: crash reports and the debug crash. */
class CrashReportTest {
    private val time = LocalDateTime.of(2026, 12, 12, 9, 5, 7)

    @AfterEach
    fun clear() = ClientCrashes.clear()

    private fun reported(title: String): ReportedException {
        val report = CrashReport(title, IllegalStateException("inner"))
        report.section("X details")["Key"] = "value"
        return ReportedException(report)
    }

    private fun CrashReport.titles() = sections.map { it.title }

    @Test
    fun `crash report file name`(@TempDir folder: File) {
        assertEquals("crash-2026-12-12_09.05.07-client.txt", ClientCrashes.fileName(time))
        val report = CrashReport("Test", RuntimeException())
        val file = ClientCrashes.save(report, File(folder, "crash-reports"), time)!!
        assertEquals(File(folder, "crash-reports/crash-2026-12-12_09.05.07-client.txt"), file)
        assertSame(file, ClientCrashes.save(report, File(folder, "other"), time))
    }

    @Test
    fun `uptime client ticks`() = assertEquals("1234 ticks / 61.700s", ClientCrashes.clientTicks(1234))

    @Test
    fun `memory entries`() {
        assertEquals("104857600 bytes (100 MiB) / 536870912 bytes (512 MiB) up to 4294967296 bytes (4096 MiB)", CrashSystemDetails.memory(104857600, 536870912, 4294967296))
        assertEquals("init: 256MiB, used: 005MiB, committed: 512MiB, max: 000MiB", CrashSystemDetails.usage(256L * 1048576, 5L * 1048576, 512L * 1048576, -1))
    }

    @Test
    fun `location text`() {
        assertEquals(
            "World: (-1,70,513), Section: (at 15,6,1 in -1,4,32; chunk contains blocks -16,-64,512 to -1,319,527), Region: (-1,1; contains chunks -32,32 to -1,63, blocks -512,-64,512 to -1,319,1023)",
            ClientCrashes.location(-1, 70, 513, -64, 319),
        )
    }

    @Test
    fun `render distance`() = assertEquals("8/12 chunks", ClientCrashes.renderDistance(8, 12))

    @Test
    fun `debug crash timing`() {
        val t = 5000L
        val hold = DebugCrashHold()
        hold.press(t)
        val actions = (50L..10050L step 50).associateWith { hold.tick(t + it) }
        assertEquals(DebugCrashHold.Action.Warning, actions[1000])
        assertEquals(DebugCrashHold.Action.Countdown(8), actions[2000])
        assertNull(actions[2050])
        assertEquals(DebugCrashHold.Action.Countdown(1), actions[9000])
        assertEquals(DebugCrashHold.Action.Countdown(0), actions[10000])
        assertEquals(DebugCrashHold.Action.Crash, actions[10050])
    }

    @Test
    fun `debug crash warning after 2001 ms`() {
        val hold = DebugCrashHold()
        hold.press(1000)
        assertEquals(DebugCrashHold.Action.Warning, hold.tick(2000))
        assertEquals(DebugCrashHold.Action.Countdown(8), hold.tick(3001))
    }

    @Test
    fun `debug crash press at monotonic 0 arms nothing`() {
        val hold = DebugCrashHold()
        hold.press(0)
        assertFalse(hold.suppressing(5000))
        for (now in 0L..20000L step 50) assertNull(hold.tick(now))
    }

    @Test
    fun `plain error reaching the main loop is unexpected`() {
        val report = ClientCrashes.mainLoop(IllegalStateException("listener"))
        assertEquals("Unexpected error", report.title)
        assertTrue(report.text(time, "c").contains("Description: Unexpected error"))
    }

    @Test
    fun `completion wrapper around a reported error reaching the main loop`() {
        assertEquals("Unexpected error", ClientCrashes.mainLoop(CompletionException(reported("X"))).title)
        assertEquals("X", ClientCrashes.mainLoop(reported("X")).title)
    }

    @Test
    fun `completion wrapper during bootstrap keeps the report`() {
        val report = ClientCrashes.startupReport("Bootstrap", CompletionException(reported("X")))
        assertEquals("X", report.title)
        assertEquals(listOf("X details", "Initialization"), report.titles())
        assertEquals("", report.sections.last()["Modules"])
        assertEquals("Bootstrap", ClientCrashes.startupReport("Bootstrap", RuntimeException()).title)
    }

    @Test
    fun `render frame wrapper`() {
        val plain = ClientCrashes.renderFrame(RuntimeException(), emptyList())
        assertEquals("Render Frame", plain.title)
        assertEquals(listOf("Render Frame Details"), plain.titles())
        assertEquals("", plain.sections[0]["Modules"])
        assertEquals("[]", plain.sections[0]["Post effects"])
        assertEquals("[a:b, c:d]", ClientCrashes.renderFrame(RuntimeException(), listOf("a:b", "c:d")).sections[0]["Post effects"])
        for (error in listOf(reported("X"), CompletionException(reported("X")))) {
            val report = ClientCrashes.renderFrame(error, emptyList())
            assertEquals("X", report.title)
            assertEquals(listOf("X details", "Render Frame Details"), report.titles())
        }
    }

    @Test
    fun `level tick wrapper after the level was removed`() {
        val report = ClientCrashes.worldTick(RuntimeException(), null)
        assertEquals("Exception in world tick", report.title)
        assertEquals(listOf("Affected level"), report.titles())
        assertEquals(listOf("Problem" to "Level is null!"), report.sections[0].entries)
    }

    @Test
    fun `incoming packet section`() {
        val report = CrashReport("X", OutOfMemoryError())
        ClientCrashes.packet(report, "set_time", org.libreblock.protocol.protocol.ProtocolStates.PLAY)
        assertEquals(listOf("Incoming Packet", "Connection"), report.titles())
        assertEquals("clientbound/minecraft:set_time", report.sections[0]["Type"])
        assertEquals("false", report.sections[0]["Is Terminal"])
        assertEquals("play", report.sections[1]["Protocol"])
        assertEquals("CLIENTBOUND", report.sections[1]["Flow"])
    }

    @Test
    fun `scheduled tasks`() {
        ClientCrashes.enabled = true
        try {
            ClientCrashes.runTask { throw IllegalStateException("dropped") }
            val inner = ReportedException(CrashReport("inner", StackOverflowError()))
            val outer = ReportedException(CrashReport("outer", inner))
            assertSame(outer, runCatching { ClientCrashes.runTask { throw outer } }.exceptionOrNull())
            assertEquals("outer", ClientCrashes.mainLoop(outer).title)
            ClientCrashes.runTask { throw ReportedException(CrashReport("plain", StackOverflowError().let { RuntimeException(it) })) }
            val fatal = AssertionError()
            assertSame(fatal, runCatching { ClientCrashes.runTask { throw fatal } }.exceptionOrNull())
        } finally {
            ClientCrashes.enabled = false
        }
    }

    @Test
    fun `worker crashes relayed and recorded`() {
        val first = RuntimeException("first")
        val second = RuntimeException("second")
        val thread = Thread("IO-Worker-1")
        ClientCrashes.relayWorker(thread, first)
        ClientCrashes.relayWorker(thread, CompletionException(second))
        val stored = runCatching { ClientCrashes.check() }.exceptionOrNull() as ReportedException
        assertEquals("Exception on worker thread", stored.report.title)
        assertSame(first, stored.report.error)
        assertEquals(listOf(second), first.suppressed.toList())
        assertEquals("IO-Worker-1", stored.report.sections.single { it.title == "ThreadInfo" }["Name"])

        ClientCrashes.record("Batching sections", RuntimeException())
        val recorded = runCatching { ClientCrashes.check() }.exceptionOrNull() as ReportedException
        assertEquals("Batching sections", recorded.report.title)
        assertEquals(listOf("Uptime", "Window", "Last reload"), recorded.report.titles())
    }

    @Test
    fun `version entries`() {
        val previous = CrashReport.version
        try {
            CrashReport.version = null
            assertEquals("Unknown", CrashReport("Loading library LWJGL system", RuntimeException()).system["LibreBlock Version"])
            CrashReport.recordVersion()
            val report = CrashReport("Bootstrap", RuntimeException())
            assertEquals("26.4", report.system["LibreBlock Version"])
            assertEquals("26.4", report.system["LibreBlock Version ID"])
        } finally {
            CrashReport.version = previous
        }
    }

    @Test
    fun `storage entries`(@TempDir folder: Path) {
        assertEquals("<path not set>", CrashSystemDetails.storage(null))
        assertEquals("<no such file>", CrashSystemDetails.storage(folder.resolve("missing").toString()))
        assertEquals("available: 1024.00, total: 4096.00", CrashSystemDetails.storage(folder.toString(), space = { 1073741824L to 4294967296L }))
        assertEquals("<invalid path>", CrashSystemDetails.storage("bad\u0000path"))
        assertEquals("ERR", CrashSystemDetails.storage(folder.toString(), space = { throw java.io.IOException() }))
    }

    @Test
    fun `process loads and frequency`() {
        assertEquals("Uptime: 100s, user: 25s (25.00%), kernel: 5s (5.00%), total: 30s (30.00%)", CrashSystemDetails.processLoads(100000, 25000, 5000))
        assertEquals("3.60", CrashSystemDetails.ghz(3600000000))
        assertEquals("2 total; -Xmx2G -Xss1M", CrashSystemDetails.flags(listOf("-Xmx2G", "-Dfoo", "-Xss1M"), "-X"))
    }

    @Test
    fun `group failure`() {
        val section = CrashReportSection("System Details")
        CrashSystemDetails.group(section, "hardware") {
            section["Processor Vendor"] = "v"
            throw IllegalStateException("no facts")
        }
        assertEquals(listOf("Processor Vendor" to "v", "hardware" to "~~ERROR~~ IllegalStateException: no facts"), section.entries)
    }

    @Test
    fun `level data unobtainable`() {
        val section = CrashReportSection("Affected level")
        ClientCrashes.spawn(section) { throw IllegalStateException("gone") }
        assertEquals(listOf("Level Data Unobtainable" to "~~ERROR~~ IllegalStateException: gone"), section.entries)
        val readable = CrashReportSection("Affected level")
        ClientCrashes.spawn(readable) { "World: (0,0,0)" }
        assertEquals(listOf("Level spawn location" to "World: (0,0,0)"), readable.entries)
    }

    @Test
    fun `unrecoverable reload failure is titled with its message`() {
        val error = IllegalStateException("broken pack")
        val report = runCatching { ClientCrashes.reloadFailed(error) }.exceptionOrNull().let { (it as ReportedException).report }
        assertEquals("broken pack", report.title)
        assertSame(error, report.error)
        assertEquals("null", (runCatching { ClientCrashes.reloadFailed(IllegalStateException()) }.exceptionOrNull() as ReportedException).report.title)
    }

    @Test
    fun `game shutdown report`() {
        val report = ClientCrashes.shutdownReport(IllegalStateException())
        assertEquals("Game shutdown", report.title)
        assertEquals(emptyList(), report.titles())
        val reported = reported("X")
        assertSame(reported.report, ClientCrashes.shutdownReport(CompletionException(reported)))
    }

    @Test
    fun `entry values`() {
        val section = CrashReportSection("S")
        section["A"] = null
        section.detail("B") { throw UnsupportedOperationException("nope") }
        assertEquals("~~NULL~~", section["A"])
        assertEquals("~~ERROR~~ UnsupportedOperationException: nope", section["B"])
    }

    @Test
    fun `surface info`() {
        assertEquals("acquired, FIFO, 1920 x 1080", ClientCrashes.surface(false, true, false, Triple("FIFO", 1920, 1080)))
        assertEquals("unconfigured", ClientCrashes.surface(false, false, false, null))
        assertEquals("MAILBOX, 800 x 600", ClientCrashes.surface(SurfaceState(presentMode = "MAILBOX", width = 800, height = 600)))
        assertEquals("unconfigured", ClientCrashes.surface(SurfaceState()))
    }

    @Test
    fun `gpu warnings and device features`() {
        val patterns = GpuWarnings.Patterns(renderer = listOf(Regex("Foo")), vendor = listOf(Regex("Bar")))
        assertEquals("renderer: Foovendor: Bar", GpuWarnings.evaluate("Foo GPU", "1.0", "Bar Inc", patterns))
        assertEquals("version: 123.45", GpuWarnings.evaluate("GPU", "123.45", "Vendor", GpuWarnings.Patterns(version = listOf(Regex("\\d+\\.\\d+")))))
        assertEquals("", GpuWarnings.evaluate("GPU", "1.0", "Vendor", GpuWarnings.NONE))
        assertEquals(
            "DeviceFeatures[dxgiSurface=false, wireframeFillMode=true, shaderDrawParameters=false, multiDrawDirectInterleaved=false, multiDrawDirectSeparate=false, multiDrawIndirect=false, drawIndirect=false, nonZeroFirstInstance=false, persistentMapping=false]",
            GpuDeviceFeatures(wireframeFillMode = true).text(),
        )
    }

    @Test
    fun `startup system entries`() {
        val section = CrashReportSection("System Details")
        ClientCrashes.clientDetails(section, null)
        val keys = section.entries.map { it.first }
        for (key in listOf("Transparency", "Render Distance", "Narrator config", "Narrator status", "Resource Packs", "Sound Cache", "Current Language")) assertFalse(key in keys, key)
        assertEquals("<not initialized>", section["Window size"])
        assertEquals("404", section["Universe"])
        assertEquals("<no surface>", section["Surface Info"])
        assertEquals("Client", section["Type"])
    }

    @Test
    fun `startup and shutdown reports have no options entries`() {
        val enabled = GameOptionsManager.enabled
        try {
            GameOptionsManager.enabled = true
            for (report in listOf(ClientCrashes.startupReport("Bootstrap", RuntimeException()), ClientCrashes.shutdownReport(RuntimeException()))) {
                val keys = report.system.entries.map { it.first }
                for (key in listOf("Transparency", "Render Distance", "Narrator config")) assertFalse(key in keys, key)
                assertEquals("<not initialized>", report.system["Window size"])
                assertEquals("404", report.system["Universe"])
            }
        } finally {
            GameOptionsManager.enabled = enabled
        }
    }

    @Test
    fun `recorded crash has the host entries once and the client entries twice`() {
        ClientCrashes.record("Batching sections", RuntimeException())
        val report = (runCatching { ClientCrashes.check() }.exceptionOrNull() as ReportedException).report
        ClientCrashes.fill(report, null)
        val keys = report.system.entries.map { it.first }
        assertEquals(listOf("Uptime", "Window", "Last reload", "Uptime", "Window", "Last reload"), report.titles())
        for (key in listOf("Operating System", "Memory", "CPUs")) assertEquals(1, keys.count { it == key }, key)
        for (key in listOf("Launched Version", "Type", "CPU")) assertEquals(2, keys.count { it == key }, key)
        assertEquals(listOf("LibreBlock Version", "LibreBlock Version ID", "Operating System"), keys.take(3))
        assertTrue(keys.indexOf("CPUs") < keys.indexOf("Launched Version"))
    }

    @Test
    fun `startup report has the host entries before the client entries`() {
        val keys = ClientCrashes.startupReport("Bootstrap", RuntimeException()).system.entries.map { it.first }
        assertEquals(listOf("LibreBlock Version", "LibreBlock Version ID", "Operating System"), keys.take(3))
        for (key in listOf("Operating System", "Launched Version", "CPU")) assertEquals(1, keys.count { it == key }, key)
        assertTrue(keys.indexOf("CPUs") < keys.indexOf("Launched Version"))
    }

    @Test
    fun `options entries need only the loaded options`() {
        val enabled = GameOptionsManager.enabled
        try {
            GameOptionsManager.enabled = true
            val section = CrashReportSection("System Details")
            ClientCrashes.clientDetails(section, null)
            val keys = section.entries.map { it.first }
            assertEquals(listOf("Transparency", "Render Distance", "Narrator config"), keys.filter { it in listOf("Transparency", "Render Distance", "Narrator config", "Narrator status", "Resource Packs", "Sound Cache", "Current Language") })
            assertEquals("OFF", section["Narrator config"])
        } finally {
            GameOptionsManager.enabled = enabled
        }
    }

    @Test
    fun `current language needs a loaded language`() {
        val section = CrashReportSection("System Details")
        ClientCrashes.clientDetails(section, null, language = "de_de")
        val keys = section.entries.map { it.first }
        assertEquals("de_de", section["Current Language"])
        assertEquals(keys.indexOf("Current Language") + 1, keys.indexOf("Locale"))
    }

    @Test
    fun `gl debug messages`() {
        val messages = GlDebugMessages()
        repeat(3) { messages.add(0x8246, 0x8251, 131185, 0x826B, "ok") }
        assertEquals("id=131185, source=API, type=OTHER, severity=NOTIFICATION, message='ok' x 3", messages.text())
        assertEquals("Unknown (0x00001234)", GlDebugMessages.severity(4660))
        repeat(12) { messages.add(0x8246, 0x824C, it, 0x9146, "m$it") }
        assertEquals(10, messages.text().lines().size)
        assertTrue(messages.text().startsWith("id=2,"))
    }

    @Test
    fun `gl debug messages are read from the driver's log on the render thread only`() {
        val log = ArrayDeque((0 until 25).toList())
        val messages = GlDebugMessages { add ->
            val count = log.size
            while (log.isNotEmpty()) {
                val id = log.removeFirst()
                add(0x8246, 0x824C, id, 0x9146, "m$id")
            }
            count
        }
        val other = Thread { messages.poll() }
        other.start()
        other.join()
        assertEquals(25, log.size)

        assertEquals((15 until 25).map { "id=$it," }, messages.text().lines().map { it.substringBefore(' ') })
        assertEquals(0, log.size)
    }

    /** A callback attaches the driver's thread to the JVM; the driver's exit handler then waits for that thread and that thread for the exiting JVM. */
    @Test
    fun `no gl debug callback is installed`() {
        for (type in listOf(OpenGlRenderSystem::class.java, DriverDebugLog::class.java)) {
            val bytes = type.classLoader.getResourceAsStream("${type.name.replace('.', '/')}.class")!!.use { it.readBytes() }
            assertFalse("glDebugMessageCallback" in String(bytes, Charsets.ISO_8859_1), type.name)
        }
    }

    @Test
    fun `gl debug output follows the verbosity option`() {
        assertTrue(GlDebugMessages.enabled(1, extension = true))
        assertFalse(GlDebugMessages.enabled(0, extension = true))
        assertFalse(GlDebugMessages.enabled(1, extension = false))
    }

    @Test
    fun `players in level`() {
        val text = ClientCrashes.player("LocalPlayerEntity", "Alex", 42, 1.5, 64.0, -3.25, "CREATIVE", 2)
        assertEquals("1 total; LocalPlayerEntity{name=Alex, id=42, pos=[1.50,64.00,-3.25], mode=CREATIVE, permission=gamemaster}", ClientCrashes.players(listOf(text)))
        assertEquals(listOf("none", "moderator", "gamemaster", "admin", "owner"), (0..4).map { ClientCrashes.permission(it) })
    }

    @Test
    fun `report text`() {
        val error = RuntimeException("boom")
        val report = CrashReport("Test title", error)
        report.section("First")["Key"] = "value"
        report.system["Type"] = "Client"
        val text = report.text(time, "a comment")
        val lines = text.split("\n")
        assertEquals("---- LibreBlock Crash Report ----", lines[0])
        assertEquals("// a comment", lines[1])
        assertEquals("", lines[2])
        assertEquals("Time: 2026-12-12 09:05:07", lines[3])
        assertEquals("Description: Test title", lines[4])
        assertEquals("", lines[5])
        assertEquals("java.lang.RuntimeException: boom", lines[6])
        assertTrue("A detailed walkthrough of the error, its code path and all known details is as follows:\n${"-".repeat(87)}\n\n" in text)
        assertTrue("\n-- First --\nDetails:\n\tKey: value\nStacktrace:\n\tat " in text)
        assertTrue(text.endsWith("-- System Details --\nDetails:\n\tLibreBlock Version: ${report.system["LibreBlock Version"]}\n\tLibreBlock Version ID: ${report.system["LibreBlock Version ID"]}\n\tType: Client"))
    }

    @Test
    fun `missing message uses the title`() {
        assertTrue(CrashReport.stackTrace(StackOverflowError(), "Unexpected error").startsWith("java.lang.StackOverflowError: Unexpected error"))
        assertTrue(CrashReport.stackTrace(IllegalStateException(), "T").startsWith("java.lang.IllegalStateException\n") || CrashReport.stackTrace(IllegalStateException(), "T").startsWith("java.lang.IllegalStateException\r\n"))
    }

    @Test
    fun `comment choice`() {
        assertEquals(34, CrashReport.COMMENTS.size)
        assertEquals(CrashReport.COMMENTS[2], CrashReport.comment(36))
        assertEquals(CrashReport.FALLBACK, CrashReport.comment(-1))
    }

    @Test
    fun `two reports of one second are both kept`(@TempDir folder: File) {
        val files = listOf("First", "Second").map { ClientCrashes.save(CrashReport(it, RuntimeException()), folder, time)!! }
        assertEquals(2, files.toSet().size)
        assertTrue("First" in files[0].readText())
        assertTrue("Second" in files[1].readText())
    }
}
