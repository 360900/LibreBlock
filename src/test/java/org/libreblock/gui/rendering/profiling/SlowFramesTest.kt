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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class SlowFramesTest {
    private val start = TimeSource.Monotonic.markNow()

    private fun frame(ms: Int) = StackedSegment("root", start, start + ms.milliseconds, listOf(StackedSegment("draw", start, start + (ms / 2).milliseconds, emptyList())))

    private fun perf(frames: SlowFrames) = buildString { SlowFrames.write(frames.changed(0.seconds, force = true)!!, this) }

    private fun roots(frames: SlowFrames) = perf(frames).lines().filter { it.isNotEmpty() && ';' !in it }.map { it.substringBeforeLast(' ') }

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
        val local = File(SlowFramesFile.NAME)
        assertFalse(local.exists())
        try {
            RunConfiguration.home = directory
            val frames = SlowFrames().apply { add(frame(60), "first") }
            SlowFramesFile().write(frames.changed(0.seconds, force = true)!!)
            assertEquals(perf(frames), directory.resolve("debug").resolve(SlowFramesFile.NAME).toFile().readText())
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
            SlowFramesFile(File(blocked, SlowFramesFile.NAME)).write(listOf(frame(60)))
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
            perf(frames).lines().filter { it.isNotEmpty() },
        )
    }

    @Test
    fun `keeps every spike of a long run by default`() {
        val frames = SlowFrames()
        for (index in 0 until 1500) frames.add(frame(60 + index), "f$index")
        assertEquals(1500, roots(frames).size)
    }

    @Test
    fun `changed frames are handed out at most every 30 seconds, and at the end`() {
        val frames = SlowFrames()
        assertNull(frames.changed(30.seconds, force = true))
        frames.add(frame(60), "a")
        assertEquals(1, frames.changed(30.seconds)?.size)
        assertNull(frames.changed(90.seconds))
        frames.add(frame(70), "b")
        assertNull(frames.changed(59.seconds))
        assertEquals(2, frames.changed(59.seconds, force = true)?.size)
        assertEquals(2, frames.changed(59.seconds, force = true)?.size) // an unfinished write is replaced at the end
        frames.add(frame(80), "c")
        assertEquals(3, frames.changed(89.seconds)?.size)
    }

    @Test
    fun `nothing is written after the last frames`() {
        val directory = Files.createTempDirectory("libreblock-slow-frames").toFile()
        try {
            val target = File(directory, "frames.perf")
            val file = SlowFramesFile(target)
            file.write(listOf(frame(60)), end = true)
            val last = target.readText()
            file.write(listOf(frame(90)))
            assertEquals(last, target.readText())
        } finally {
            directory.deleteRecursively()
        }
    }
}
