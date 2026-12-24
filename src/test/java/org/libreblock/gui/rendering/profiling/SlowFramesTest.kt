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

package org.libreblock.gui.rendering.profiling

import de.bixilon.kutil.profiler.stack.StackedSegment
import org.junit.jupiter.api.Test
import org.libreblock.terminal.RunConfiguration
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class SlowFramesTest {
    private val start = TimeSource.Monotonic.markNow()

    private fun frame(ms: Int) = StackedSegment("root", start, start + ms.milliseconds, listOf(StackedSegment("draw", start, start + (ms / 2).milliseconds, emptyList())))

    private fun roots(frames: SlowFrames) = frames.perf().lines().filter { it.isNotEmpty() && ';' !in it }.map { it.substringBeforeLast(' ') }

    @Test
    fun `keeps the slowest frames, slowest first`() {
        val frames = SlowFrames(keep = 3)
        for ((index, ms) in listOf(30, 3000, 25, 40, 50, 21).withIndex()) frames.add(frame(ms), "f$index")
        assertEquals(listOf("f1", "f4", "f3"), roots(frames))
    }

    @Test
    fun `fast frames and frames faster than every kept one are not kept`() {
        val frames = SlowFrames(keep = 2)
        assertFalse(frames.add(frame(20), "fast"))
        assertTrue(frames.add(frame(100), "a"))
        assertTrue(frames.add(frame(90), "b"))
        assertFalse(frames.add(frame(90), "c"))
        assertTrue(frames.add(frame(95), "d"))
        assertEquals(listOf("a", "d"), roots(frames))
    }

    @Test
    fun `the frames are written below the home folder, not into the working directory`() {
        val home = RunConfiguration.home
        val directory = Files.createTempDirectory("libreblock-slow-frames")
        val local = File(SlowFrames.FILE)
        assertFalse(local.exists())
        try {
            RunConfiguration.home = directory
            val frames = SlowFrames().apply { add(frame(60), "first") }
            frames.write()
            assertEquals(frames.perf(), directory.resolve("debug").resolve(SlowFrames.FILE).toFile().readText())
            assertFalse(local.exists())
        } finally {
            RunConfiguration.home = home
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a file that can not be written does not throw`() {
        val directory = Files.createTempDirectory("libreblock-slow-frames").toFile()
        try {
            val blocked = File(directory, "blocked").apply { writeText("a file, not a folder") }
            SlowFrames().apply { add(frame(60), "first") }.write(File(blocked, SlowFrames.FILE))
            assertEquals("a file, not a folder", blocked.readText())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `each frame keeps its step timings under its own root`() {
        val frames = SlowFrames()
        frames.add(frame(60), "first")
        frames.add(frame(80), "second")
        assertEquals(
            listOf("second 40000000", "second;draw 40000000", "first 30000000", "first;draw 30000000"),
            frames.perf().lines().filter { it.isNotEmpty() },
        )
    }
}
