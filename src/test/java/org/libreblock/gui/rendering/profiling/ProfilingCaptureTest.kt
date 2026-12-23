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

package org.libreblock.gui.rendering.profiling

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.terminal.RunConfiguration
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.zip.ZipFile
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Part 5 of spec other/gaps-9: the F3 + L profiling capture. */
class ProfilingCaptureTest {
    private val time = LocalDateTime.of(2026, 12, 12, 9, 5, 7)

    private fun node(name: String, duration: Long, count: Long, vararg children: ProfileNode) = ProfileNode(name).apply {
        this.duration = duration
        this.count = count
        for (child in children) this.children[child.name] = child
    }

    private fun rows(text: String) = text.substringAfter("--- BEGIN PROFILE DUMP ---\n\n").substringBefore("--- END PROFILE DUMP ---").lines().filter { it.isNotEmpty() }

    @Test
    fun `stop message`() {
        assertEquals(listOf("10.01", 600, "59.93"), ProfilingCapture.stopped(10012300000, 600).toList())
    }

    @Test
    fun `profile header`() {
        val text = ProfileDump(ProfileNode(ProfileNode.ROOT), 600, 10012300000, "26.4").text("c")
        val lines = text.lines()
        assertEquals("---- LibreBlock Profiler Results ----", lines[0])
        assertEquals("// c", lines[1])
        assertEquals("Version: 26.4", lines[3])
        assertEquals("Time span: 10012 ms", lines[4])
        assertEquals("Tick span: 600 ticks", lines[5])
        assertEquals("// This is approximately 59.93 ticks per second. It should be 20 ticks per second", lines[6])
        assertEquals(15, ProfileDump.COMMENTS.size)
    }

    @Test
    fun `archive name`() {
        assertEquals("2026-12-12_09_05_07-My World-26_4.zip", ProfilingCapture.archiveName(time, "My World", "26.4") { false })
        val taken = setOf("2026-12-12_09_05_07-My World-26_4.zip")
        assertEquals("2026-12-12_09_05_07-My World-26_4 (1).zip", ProfilingCapture.archiveName(time, "My World", "26.4") { it in taken })
        assertEquals("unknown", ProfilingCapture.level(null, null))
        assertEquals("Server", ProfilingCapture.level(null, "Server"))
        assertEquals("World", ProfilingCapture.level("World", "Server"))
        val long = ProfilingCapture.archiveName(time, "x".repeat(400), "26.4") { !it.endsWith(" (1).zip") }
        assertEquals(255, long.length)
        assertTrue(long.endsWith(" (1).zip"))
        assertEquals("_CON_", ProfilingCapture.sanitizeName("CON"))
        assertEquals("_com1_", ProfilingCapture.sanitizeName("com1"))
        assertEquals("a_b_c_d", ProfilingCapture.sanitizeName("a/b:c.d"))
    }

    @Test
    fun `csv files`() {
        val cpu = ProfilingCapture.Sampler("cpu#0", "cpu").apply { values[1] = 12.5; values[2] = 50.0 }
        assertEquals("@tick,cpu#0\r\n1,12.5\r\n2,50.0\r\n", ProfilingCapture.csv(listOf(cpu)))
        assertEquals("chunk_rendering", ProfilingCapture.sanitize("chunk rendering"))
        assertEquals("heap_mib", ProfilingCapture.sanitize("heap MiB".lowercase()))
        val ticktime = ProfilingCapture.Sampler("ticktime", "ticking").apply { values[4] = 33333333.0 }
        assertEquals("@tick,ticktime\r\n4,3.3333333E7\r\n", ProfilingCapture.csv(listOf(ticktime)))
        val empty = ProfilingCapture.Sampler("gpuUtilization", "gpu")
        assertEquals("@tick,gpuUtilization\r\n-2147483648,0.0\r\n", ProfilingCapture.csv(listOf(empty)))
        assertEquals("@tick,\"a,b\"\r\n1,1.0\r\n", ProfilingCapture.csv(listOf(ProfilingCapture.Sampler("a,b", "x").apply { values[1] = 1.0 })))
        val gap = ProfilingCapture.Sampler("s", "x").apply { values[1] = 1.0; values[3] = 3.0 }
        assertEquals("@tick,s\r\n1,1.0\r\n2,0.0\r\n3,3.0\r\n", ProfilingCapture.csv(listOf(gap)))
        // project deviation: a sampler that never got a sample does not start the rows at the lowest frame
        val unmeasured = ProfilingCapture.Sampler("cpu#1", "cpu")
        assertEquals("@tick,cpu#0,cpu#1\r\n1,12.5,0.0\r\n2,50.0,0.0\r\n", ProfilingCapture.csv(listOf(cpu, unmeasured)))
    }

    @Test
    fun `number text`() {
        assertEquals(listOf("1.6666666E7", "5.0E-4", "1.0E7", "9999999.0", "0.001", "0.0", "-2.5", "NaN", "Infinity", "-Infinity"), listOf(16666666.0, 0.0005, 10000000.0, 9999999.0, 0.001, 0.0, -2.5, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).map { ProfilingCapture.number(it) })
    }

    @Test
    fun `same named samplers are averaged within a frame`() {
        val capture = ProfilingCapture(0)
        capture.register("shared-queue-size", "consecutive-executors")
        capture.startFrame(10)
        capture.sample("shared-queue-size", "consecutive-executors", 2.0)
        capture.sample("shared-queue-size", "consecutive-executors", 4.0)
        assertEquals("@tick,shared-queue-size\r\n1,3.0\r\n", capture.metrics()["client/metrics/consecutive-executors.csv"])
    }

    @Test
    fun `metrics by category`() {
        val capture = ProfilingCapture(0)
        capture.register("gpuUtilization", "gpu")
        capture.sample("cpu#0", "cpu", 1.0)
        capture.startFrame(10)
        capture.sample("totalChunks", "chunk rendering", 5.0)
        assertEquals(setOf("client/metrics/gpu.csv", "client/metrics/chunk_rendering.csv"), capture.metrics().keys)
    }

    @Test
    fun `stop uses the monotonic clock`() {
        val capture = ProfilingCapture(1000)
        capture.startFrame(1000 + 9_000_000_000)
        assertFalse(capture.endFrame(1000 + ProfilingCapture.DURATION, null))
        capture.startFrame(1000 + ProfilingCapture.DURATION)
        assertTrue(capture.endFrame(1001 + ProfilingCapture.DURATION, null))
        val stopped = ProfilingCapture(0)
        stopped.stopRequested = true
        assertTrue(stopped.endFrame(1, null))
    }

    @Test
    fun `a failed deviation and profiling dump are logged and left empty`() {
        val failures = ArrayList<String>()
        val now = LocalDateTime.of(2026, 12, 12, 9, 5, 7, 123_000_000)
        val capture = ProfilingCapture(0, clock = { now }, log = { name, _ -> failures += name }, render = { throw IllegalStateException("broken dump") })
        capture.startFrame(0)
        capture.endFrame(10_000_000, null)
        capture.startFrame(10_000_000)
        capture.endFrame(40_000_000, null)
        val deviation = "client/deviations/ticktime/2@2026-12-12_09.05.07.123.txt"
        assertEquals(listOf(deviation to ""), capture.deviations)
        assertEquals("", String(capture.entries(40_000_000).toMap()["client/profiling.txt"]!!, StandardCharsets.UTF_8))
        assertEquals(listOf(deviation, "client/profiling.txt"), failures)
    }

    @Test
    fun `deviations`() {
        assertTrue(ProfilingCapture.deviates(10000000, 30000000))
        assertFalse(ProfilingCapture.deviates(10000000, 29999999))
        assertTrue(ProfilingCapture.deviates(0, 30000000))
        val now = LocalDateTime.of(2026, 12, 12, 9, 5, 7, 123_000_000)
        val capture = ProfilingCapture(0, clock = { now })
        var t = 0L
        for (frame in 1..57) {
            capture.startFrame(t)
            t += if (frame == 57) 30_000_000 else 10_000_000
            capture.endFrame(t, null)
        }
        assertEquals(listOf("client/deviations/ticktime/57@2026-12-12_09.05.07.123.txt"), capture.deviations.map { it.first })
    }

    @Test
    fun `the first frame never deviates, a later one after an empty frame does`() {
        val now = LocalDateTime.of(2026, 12, 12, 9, 5, 7, 123_000_000)
        val first = ProfilingCapture(0, clock = { now })
        first.startFrame(0)
        first.endFrame(30_000_000, null)
        assertEquals(emptyList(), first.deviations)

        val second = ProfilingCapture(0, clock = { now })
        second.startFrame(0)
        second.endFrame(0, null)
        second.startFrame(0)
        second.endFrame(30_000_000, null)
        assertEquals(listOf("client/deviations/ticktime/2@2026-12-12_09.05.07.123.txt"), second.deviations.map { it.first })
    }

    @Test
    fun `archives go to the game directory`() {
        assertEquals(RunConfiguration.home.resolve("debug").resolve("profiling"), ProfilingCapture.folder())
    }

    @Test
    fun `archive writing`(@TempDir directory: Path) {
        val entries = listOf("system.txt" to "a: b".toByteArray(), "client" to ByteArray(0), "client/options.txt" to "x".toByteArray(), "other/profiling.txt" to "p".toByteArray())
        val archive = ProfilingCapture.write(directory.resolve("debug/profiling"), { "name.zip" }, entries)
        assertEquals(directory.resolve("debug/profiling/name.zip").toFile(), archive)
        assertFalse(Files.exists(directory.resolve("debug/profiling/name.zip_tmp")))
        ZipFile(archive).use { zip -> assertEquals(listOf("system.txt", "client", "other/profiling.txt"), zip.entries().toList().map { it.name }) }
        assertEquals("debug/profiling/name.zip", Path.of(ProfilingCapture.FOLDER, "name.zip").toString().replace(File.separatorChar, '/'))

        val blocked = directory.resolve("file")
        Files.writeString(blocked, "")
        val folder = assertFailsWith<Exception> { ProfilingCapture.write(blocked.resolve("debug/profiling"), { "name.zip" }, entries) }
        assertFalse(folder is ProfilingCapture.ArchiveFailure)
        assertFailsWith<ProfilingCapture.ArchiveFailure> { ProfilingCapture.write(directory.resolve("other"), { throw IllegalStateException("no name") }, entries) }
    }

    @Test
    fun `tree rows`() {
        val root = node("root", 100, 10, node("a", 60, 10), node("b", 30, 5))
        assertEquals(listOf("[00] a(10/1) - 60.00%/60.00%", "[00] b(5/1) - 30.00%/30.00%", "[00] unspecified(10/1) - 10.00%/10.00%"), rows(ProfileDump(root, 10, 1000, "26.4").text("c")))
        assertTrue(rows(ProfileDump(node("root", 100, 1, node("c", 100, 1)), 10, 1000, "26.4").text("c")).isEmpty())
        val single = node("root", 16777217, 1, node("a", 16777000, 1), node("b", 216, 1))
        assertEquals(listOf("[00] a(1/1) - 100.00%/100.00%", "[00] b(1/1) - 0.00%/0.00%"), rows(ProfileDump(single, 1, 1000, "26.4").text("c")))
        val zero = node("root", 10, 1, node("a", 6, 5))
        assertEquals(listOf("[00] a(5/Infinity) - 60.00%/60.00%", "[00] unspecified(1/Infinity) - 40.00%/40.00%"), rows(ProfileDump(zero, 0, 1000, "26.4").text("c")))
    }

    @Test
    fun `nested tree`() {
        val root = node("root", 100, 1, node("a", 80, 2, node("x", 40, 2), node("y", 20, 1)), node("b", 20, 1))
        assertEquals(
            listOf("[00] a(2/2) - 80.00%/80.00%", "[01] |   x(2/2) - 50.00%/40.00%", "[01] |   y(1/1) - 25.00%/20.00%", "[01] |   unspecified(2/2) - 25.00%/20.00%", "[00] b(1/1) - 20.00%/20.00%"),
            rows(ProfileDump(root, 1, 1000, "26.4").text("c")),
        )
    }

    @Test
    fun `counter dump`() {
        val text = ProfileDump(ProfileNode(ProfileNode.ROOT), 10, 1000, "26.4", mapOf("clientTick" to mapOf(listOf("root", "tick") to 20L))).text("c")
        assertTrue("--- BEGIN COUNTER DUMP ---\n\n-- Counter: clientTick --\n[00] root total:0/20 average: 0/2\n[01] |   tick total:20/20 average: 2/2\n\n\n--- END COUNTER DUMP ---\n\n" in text)
        assertFailsWith<ArithmeticException> { ProfileDump(ProfileNode(ProfileNode.ROOT), 0, 1000, "26.4", mapOf("clientTick" to mapOf(listOf("root") to 1L))).text("c") }
    }
}
