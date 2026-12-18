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

package org.libreblock.gui.rendering.system.opengl

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.lwjgl.opengl.GL32
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenGlReadbackTest {

    private class Fixture {
        val deletedSync = mutableListOf<Long>()
        val deletedBuffers = mutableListOf<Int>()

        fun readback(
            size: Vec2i = Vec2i(1, 1),
            sync: Long = 7L,
            buffer: Int = 9,
            waitSync: (Long) -> Int = { 0 },
            readPixels: (RGBA8Buffer) -> Unit = { error("must not be read") },
            deleteSync: (Long) -> Unit = { deletedSync += it },
            deleteBuffer: (Int) -> Unit = { deletedBuffers += it },
        ) = OpenGlReadback(size, sync, buffer, waitSync, readPixels, deleteSync, deleteBuffer)
    }

    @Test
    fun `cancel releases the fence and pixel pack buffer once`() {
        val fixture = Fixture()
        val readback = fixture.readback(size = Vec2i(2, 2), sync = 7L, buffer = 9)

        assertFalse(readback.ready)
        readback.cancel()
        assertEquals(listOf(7L), fixture.deletedSync)
        assertEquals(listOf(9), fixture.deletedBuffers)

        readback.cancel()
        assertEquals(listOf(7L), fixture.deletedSync)
        assertEquals(listOf(9), fixture.deletedBuffers)
        assertFalse(readback.ready)
        assertFailsWith<IllegalStateException> { readback.take() }
    }

    @Test
    fun `take waits for the fence and releases the fence and pixel pack buffer`() {
        val fixture = Fixture()
        var waits = 0
        val readback = fixture.readback(
            sync = 11L,
            buffer = 13,
            waitSync = { waits++; GL32.GL_ALREADY_SIGNALED },
            readPixels = { buffer -> buffer.setRGBA(0, 0, 1, 2, 3, 4) },
        )

        assertTrue(readback.ready)
        val buffer = readback.take()
        assertEquals(1, waits)
        assertEquals(1, buffer.getRGBA(0, 0).red)
        assertEquals(listOf(11L), fixture.deletedSync)
        assertEquals(listOf(13), fixture.deletedBuffers)

        readback.cancel()
        assertEquals(listOf(11L), fixture.deletedSync)
        assertEquals(listOf(13), fixture.deletedBuffers)
        assertFalse(readback.ready)
    }

    @Test
    fun `a failed take still releases the fence and pixel pack buffer`() {
        val fixture = Fixture()
        val readback = fixture.readback(
            sync = 17L,
            buffer = 19,
            waitSync = { GL32.GL_CONDITION_SATISFIED },
            readPixels = { throw IllegalStateException("map failed") },
        )

        val error = assertFailsWith<IllegalStateException> { readback.take() }
        assertEquals("map failed", error.message)
        assertEquals(listOf(17L), fixture.deletedSync)
        assertEquals(listOf(19), fixture.deletedBuffers)
        assertFailsWith<IllegalStateException> { readback.take() }
        assertEquals(listOf(17L), fixture.deletedSync)
        assertEquals(listOf(19), fixture.deletedBuffers)
    }

    @Test
    fun `release deletes the buffer even when deleting the fence fails`() {
        val fixture = Fixture()
        val readback = fixture.readback(
            sync = 23L,
            buffer = 29,
            deleteSync = { fixture.deletedSync += it; throw IllegalStateException("sync") },
        )

        val error = assertFailsWith<IllegalStateException> { readback.cancel() }
        assertEquals("sync", error.message)
        assertEquals(listOf(23L), fixture.deletedSync)
        assertEquals(listOf(29), fixture.deletedBuffers)
    }

    @Test
    fun `a zero fence is immediately ready and only frees the buffer`() {
        val fixture = Fixture()
        val readback = fixture.readback(
            sync = 0L,
            buffer = 31,
            waitSync = { error("must not wait") },
            readPixels = { buffer -> buffer.setRGBA(0, 0, 5, 6, 7, 8) },
        )

        assertTrue(readback.ready)
        val buffer = readback.take()
        assertEquals(5, buffer.getRGBA(0, 0).red)
        assertTrue(fixture.deletedSync.isEmpty())
        assertEquals(listOf(31), fixture.deletedBuffers)
    }
}
