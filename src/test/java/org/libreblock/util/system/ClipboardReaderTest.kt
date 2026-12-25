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

package org.libreblock.util.system

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull

@Timeout(10)
class ClipboardReaderTest {

    @Test
    fun `the clipboard is read on another thread and handed out once it is there`() {
        var thread: Thread? = null
        val answer = CountDownLatch(1)
        val reader = ClipboardReader { thread = Thread.currentThread(); answer.await(2, TimeUnit.SECONDS); "text" }
        val fetch = reader.fetch()
        assertEquals(false, fetch.isDone)
        answer.countDown()
        assertEquals("text", reader.get())
        assertEquals(true, fetch.isDone)
        assertNotSame(Thread.currentThread(), thread)
    }

    @Test
    fun `an owner that does not answer gives no text after the time limit`() {
        val never = CountDownLatch(1)
        val reader = ClipboardReader(50L) { never.await(3, TimeUnit.SECONDS); "late" }
        val start = System.nanoTime()
        reader.fetch()
        assertNull(reader.get())
        assertEquals(true, System.nanoTime() - start < 2_000_000_000L)
        never.countDown()
    }

    @Test
    fun `a fetched text serves a held key, a new fetch and an own copy read again`() {
        val reads = AtomicInteger()
        val reader = ClipboardReader(keep = 60_000L) { "text ${reads.incrementAndGet()}" }
        reader.fetch()
        assertEquals("text 1", reader.get())
        assertEquals("text 1", reader.get())
        reader.fetch()
        assertEquals("text 2", reader.get())
        reader.forget()
        assertEquals("text 3", reader.get())
    }

    @Test
    fun `a text is not kept for ever`() {
        val reads = AtomicInteger()
        val reader = ClipboardReader(keep = 0L) { "text ${reads.incrementAndGet()}" }
        assertEquals("text 1", reader.get())
        assertEquals("text 2", reader.get())
    }

    @Test
    fun `a clipboard that fails gives no text`() {
        assertNull(ClipboardReader { throw IllegalStateException("broken") }.get())
    }
}
