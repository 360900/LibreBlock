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

package org.libreblock.gui.rendering.reload

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import org.libreblock.gui.rendering.system.base.texture.array.ReadAhead
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReloadFramesTest {
    private val events = ArrayList<String>()

    private fun frames() = ReloadFrames { action -> events += "frame"; action() }

    @Test
    fun `short steps share a frame and work waits for those before it`() {
        val frames = frames()
        frames.gl("a") { events += "a" }
        frames.gl("b") { events += "b" }
        assertEquals(emptyList<String>(), events)
        assertEquals(1, frames.work("work") { events += "work"; 1 })
        frames.gl("c") { events += "c" }
        frames.flush()
        assertEquals(listOf("frame", "a", "b", "work", "frame", "c"), events)
    }

    @Test
    fun `a frame ends once its time is used up, after at least one step`() {
        fun steps(cost: Long): Int {
            var now = 0L
            var steps = 0
            ReloadFrames.budget({ now }) { steps++; now += cost; steps < 100 }
            return steps
        }
        assertEquals(1, steps(ReloadFrames.FRAME_BUDGET * 10))
        assertEquals(4, steps(ReloadFrames.FRAME_BUDGET / 4))
        assertEquals(100, steps(0))
    }

    @Test
    fun `steps longer than a frame are not put together`() {
        val frames = frames()
        repeat(2) { frames.gl("long") { Thread.sleep(20); events += "long" } }
        frames.flush()
        assertEquals(listOf("frame", "long", "frame", "long"), events)
    }

    @Test
    fun `a frame uploads only as many pixels as the GPU takes in it`() {
        val frames = frames()
        frames.gl("upload", List(5) { ReloadFrames.Upload(ReloadFrames.FRAME_BYTES / 2) { events += "upload" } })
        frames.gl("a") { events += "a" }
        frames.flush()
        assertEquals(listOf("frame", "upload", "upload", "frame", "upload", "upload", "frame", "upload", "a"), events)
    }

    @Test
    @Timeout(20)
    fun `pixels that are not put together yet are waited for between two frames`() {
        val frames = frames()
        val render = Thread.currentThread()
        val ahead = ReadAhead(List(3) { 1L }, 1) { // each one starts once the one before is uploaded, and ends once it is waited for
            while (Thread.currentThread() !== render && render.state != Thread.State.WAITING) Thread.sleep(1)
            it
        }
        frames.gl("upload", List(3) { ReloadFrames.Upload(1, ahead) { assertTrue(ahead.ready, "waits in the frame"); events += "upload ${ahead.take()}" } })
        frames.flush()
        assertEquals(listOf("frame", "upload 0", "frame", "upload 1", "frame", "upload 2"), events)
    }

    @Test
    fun `waiting draws a frame between two questions`() {
        val frames = frames()
        frames.gl("a") { events += "a" }
        var asked = 0
        frames.await("wait") { events += "asked"; ++asked == 3 }
        assertEquals(listOf("frame", "a", "asked", "frame", "asked", "frame", "asked"), events)
        ReloadFrames().await("wait") { events += "once"; false }
        assertEquals("once", events.last())
    }

    @Test
    fun `on the render thread everything runs at once and in order`() {
        val frames = ReloadFrames()
        frames.gl("a") { events += "a" }
        frames.work("work") { events += "work" }
        frames.gl("b") { events += "b" }
        assertEquals(listOf("a", "work", "b"), events)
    }

    @Test
    fun `a failed step ends the reload`() {
        val frames = frames()
        frames.gl("a") { throw IllegalStateException("a") }
        frames.gl("b") { events += "b" }
        assertThrows<IllegalStateException> { frames.flush() }
        assertEquals(listOf("frame"), events)
    }
}
