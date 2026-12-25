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

package org.libreblock.gui.rendering.system.opengl.buffer.texel

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramCompiler
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.libreblock.gui.rendering.system.window.SharedContext
import org.lwjgl.opengl.GL11.GL_NO_ERROR
import org.lwjgl.opengl.GL11.glGetError
import org.lwjgl.opengl.GL15.GL_BUFFER_SIZE
import org.lwjgl.opengl.GL15.glBindBuffer
import org.lwjgl.opengl.GL15.glGetBufferParameteri
import org.lwjgl.opengl.GL15.glGetBufferSubData
import org.lwjgl.opengl.GL15.glIsBuffer
import org.lwjgl.opengl.GL30.glGetTexLevelParameteri
import org.lwjgl.opengl.GL31.GL_COPY_READ_BUFFER
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER
import org.lwjgl.opengl.GL31.GL_TEXTURE_BUFFER_DATA_STORE_BINDING
import org.lwjgl.system.MemoryUtil.memAllocInt
import java.util.concurrent.CountDownLatch
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OpenGlTexelArenaGrowthTest {

    /** Hands a larger buffer out only once [ready]; [refuse] refuses it as a full GPU does, [full] every buffer */
    private class Storage(system: OpenGlRenderSystem) : OpenGlTexelStorage(system) {
        var ready = true
        var refuse = false
        var full = false
        var limit: Int? = null
        /** Its thread makes the larger buffers */
        var compiler: ProgramCompiler? = null
        val requests = ArrayList<Long>()
        val made = ArrayList<Int>()

        override fun limit() = limit ?: super.limit()

        override fun start(create: () -> Int?) = compiler?.start(create) ?: super.start(create)

        override fun create(bytes: Long) = if (full) null else super.create(bytes)?.also { made += it }

        override fun prepare(bytes: Long): Pending {
            requests += bytes
            if (compiler != null) return super.prepare(bytes)
            val buffer = if (refuse || full) null else super.prepare(bytes).take()!!.also { made += it }
            return object : Pending {
                override val done get() = ready
                override fun take() = buffer
            }
        }
    }

    private class Scene(private val system: OpenGlRenderSystem) {
        val storage = Storage(system)
        val arena = OpenGlTexelArena(system, storage)

        fun buffer(size: Int, value: Int) = OpenGlArenaTexelBuffer(system, arena, memAllocInt(size * TexelBuffer.INTS).also { for (index in 0 until it.limit()) it.put(index, value + index) }).apply { init() }

        /** The first texel of [buffer], and its last, as a shader reads them */
        fun assertDrawn(buffer: OpenGlArenaTexelBuffer, value: Int, first: Int = value) {
            val handle = handle(buffer)
            assertContentEquals(IntArray(4) { first + it }, read(handle, buffer.start))
            val last = (buffer.texels - 1) * TexelBuffer.INTS
            if (last > 0) assertContentEquals(IntArray(4) { value + last + it }, read(handle, buffer.start + buffer.texels - 1))
        }

        fun handle(buffer: OpenGlArenaTexelBuffer): Int {
            buffer.bind(system.textureUnits.texelBuffer)
            return glGetTexLevelParameteri(GL_TEXTURE_BUFFER, 0, GL_TEXTURE_BUFFER_DATA_STORE_BINDING)
        }

        /** The texels of the buffer that [buffer] is drawn from */
        fun size(buffer: OpenGlArenaTexelBuffer): Int {
            glBindBuffer(GL_COPY_READ_BUFFER, handle(buffer))
            return glGetBufferParameteri(GL_COPY_READ_BUFFER, GL_BUFFER_SIZE) / TexelBuffer.BYTES
        }

        private fun read(handle: Int, texel: Int): IntArray {
            glBindBuffer(GL_COPY_READ_BUFFER, handle)
            return IntArray(4).also { glGetBufferSubData(GL_COPY_READ_BUFFER, texel.toLong() * TexelBuffer.BYTES, it) }
        }

        /** The frames until [buffer] moved to where [first] is */
        fun grown(buffer: OpenGlArenaTexelBuffer, first: OpenGlArenaTexelBuffer): Int {
            var frames = 0
            while (buffer.texture !== first.texture) {
                arena.advance()
                check(++frames < 100) { "does not grow" }
            }
            return frames
        }
    }

    private fun scene(action: Scene.() -> Unit) = OffscreenGl.use {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        context::thread.forceSet(Thread.currentThread())
        Rendering.runInContext(context) {
            Scene(OpenGlRenderSystem(context, log = false).also { context::system.forceSet(it) }).action()
            assertEquals(GL_NO_ERROR, glGetError())
        }
    }

    private val quarter = OpenGlTexelArena.INITIAL / 4

    @Test
    fun `what does not fit is drawn from its own buffer until the arena grew`() = scene {
        storage.ready = false
        val filling = List(4) { buffer(quarter, it * 100) }
        val before = handle(filling[0])
        val late = buffer(64, 7000)

        assertEquals(before, handle(filling[0])) // nothing waits for a larger buffer while a mesh loads
        assertNotSame(filling[0].texture, late.texture)
        repeat(5) { arena.advance() }
        assertEquals(before, handle(filling[0]))
        assertDrawn(late, 7000)

        storage.ready = true
        grown(late, filling[0])
        assertNotEquals(before, handle(filling[0]))
        assertFalse(glIsBuffer(before))
        for ((index, buffer) in filling.withIndex()) assertDrawn(buffer, index * 100)
        assertDrawn(late, 7000)
        assertEquals(1, storage.requests.size)
    }

    @Test
    fun `the copy is spread over frames and keeps what changes meanwhile`() = scene {
        val filling = MutableList(4) { buffer(quarter, it * 100) }
        val small = buffer(64, 50)
        grown(small, filling[0]) // 48 MiB
        while (filling.last().texture === filling[0].texture) filling += buffer(quarter, filling.size * 100)
        val late = filling.last()

        arena.advance()
        filling[0].update(0, IntArray(4) { 5000 + it }) // copied already
        filling[4].update(0, IntArray(4) { 6000 + it }) // still to copy
        filling[1].unload()
        val replaced = buffer(quarter, 900) // takes the freed range, copied already
        assertSame(filling[0].texture, replaced.texture)
        assertNotSame(filling[0].texture, late.texture) // not done in one frame
        grown(late, filling[0])

        assertDrawn(filling[0], 0, 5000)
        assertDrawn(filling[4], 400, 6000)
        assertDrawn(replaced, 900)
        assertDrawn(small, 50)
        for (index in listOf(2, 3, filling.size - 1)) assertDrawn(filling[index], index * 100)
    }

    @Test
    fun `no larger buffer is made before something does not fit`() = scene {
        val filling = List(4) { buffer(quarter, it) }
        repeat(10) { arena.advance() }
        assertEquals(emptyList(), storage.requests)
        for (buffer in filling) buffer.unload()
    }

    @Test
    fun `a refused growth keeps everything and ends`() = scene {
        val filling = List(4) { buffer(quarter, it * 100) }
        val before = handle(filling[0])
        storage.refuse = true
        val late = List(20) { buffer(64, 7000 + it).also { arena.advance() } }
        assertEquals(1, late.map { it.texture }.toSet().size)
        assertEquals(before, handle(filling[0]))
        for ((index, buffer) in filling.withIndex()) assertDrawn(buffer, index * 100)
        for ((index, buffer) in late.withIndex()) assertDrawn(buffer, 7000 + index)
        assertEquals(storage.requests.sortedDescending(), storage.requests) // each asks for less
        assertTrue(storage.requests.size <= 3, "${storage.requests}")
    }

    @Test
    fun `a full GPU keeps what there is`() = scene {
        val filling = List(4) { buffer(quarter, it * 100) }
        storage.full = true
        val late = List(3) { buffer(64, 7000 + it).also { arena.advance() } }
        for ((index, buffer) in filling.withIndex()) assertDrawn(buffer, index * 100)
        for ((index, buffer) in late.withIndex()) assertDrawn(buffer, 7000 + index)
        for (buffer in filling + late) buffer.unload()
        for (made in storage.made) assertFalse(glIsBuffer(made))
    }

    @Test
    fun `what waits shares one texture`() = scene {
        storage.ready = false
        repeat(4) { buffer(quarter, it) }
        assertEquals(1, List(200) { buffer(64, it) }.map { it.texture }.toSet().size)
    }

    @Test
    fun `unloading everything drops an unfinished growth`() = scene {
        for (frames in 0..1) {
            storage.ready = true
            val first = buffer(quarter, 1)
            val filling = List(3) { buffer(quarter, it) }.toMutableList()
            val small = buffer(64, 1)
            grown(small, first)
            while (filling.last().texture === first.texture) filling += buffer(quarter, 5)
            storage.ready = frames > 0
            arena.advance()
            assertNotSame(first.texture, filling.last().texture)
            for (buffer in filling + first + small) buffer.unload()
            storage.ready = true
            arena.advance()
            for (made in storage.made) assertFalse(glIsBuffer(made), "$frames: $made of ${storage.made}")
        }
        assertDrawn(buffer(64, 3), 3)
    }

    @Test
    fun `no buffer texture is larger than the driver allows`() = scene {
        val limit = 1 shl 16
        storage.limit = limit
        val filling = List(2) { buffer(limit / 2, it * 100) }
        val late = List(3) { buffer(limit / 2, 7000 + it * 100) }
        repeat(5) { arena.advance() }
        for (buffer in filling + late) {
            assertTrue(size(buffer) <= limit, "${size(buffer)}")
            assertTrue(buffer.start + buffer.texels <= limit)
        }
        for ((index, buffer) in filling.withIndex()) assertDrawn(buffer, index * 100)
        for ((index, buffer) in late.withIndex()) assertDrawn(buffer, 7000 + index * 100)

        val large = buffer(limit + 1, 9000)
        assertNull(large.page)
        assertEquals(limit + 1, size(large)) // of its own, as large as it is
        assertEquals(emptyList(), storage.requests)
    }

    @Test
    fun `a growth goes on when the thread that makes the buffer ends`() = scene {
        val end = CountDownLatch(1)
        val context = object : SharedContext {
            override fun bind() { end.await(); throw IllegalStateException("synthetic") }
            override fun unbind() = Unit
            override fun destroy() = Unit
        }
        val compiler = ProgramCompiler(listOf(context), {}, { null }, {})
        storage.compiler = compiler
        val filling = List(4) { buffer(quarter, it * 100) }
        val late = buffer(64, 7000)
        arena.advance()
        assertTrue(arena.growing)
        end.countDown()
        while (compiler.start { null } != null) Thread.sleep(1)
        grown(late, filling[0])
        assertDrawn(late, 7000)
        assertDrawn(filling[3], 300)
        assertEquals(1, storage.requests.size)
        compiler.close()
    }

    @Test
    fun `what waits moves in once there is room after a refused growth`() = scene {
        val filling = List(4) { buffer(quarter, it * 100) }
        storage.refuse = true
        val late = List(8) { buffer(64, 7000 + it * 300).also { arena.advance() } }
        repeat(5) { arena.advance() }
        val page = handle(late[0])
        for (buffer in late) assertNotSame(filling[0].texture, buffer.texture)

        filling[1].unload()
        arena.advance()
        for ((index, buffer) in late.withIndex()) {
            assertSame(filling[0].texture, buffer.texture)
            assertDrawn(buffer, 7000 + index * 300)
        }
        assertFalse(glIsBuffer(page))
        for (index in listOf(0, 2, 3)) assertDrawn(filling[index], index * 100)
    }

    @Test
    fun `what waits moves in over several frames`() = scene {
        storage.ready = false
        val first = buffer(OpenGlTexelArena.INITIAL, 0)
        buffer(2 * OpenGlTexelArena.INITIAL, 0).unload() // the size of the growth
        val late = List(8) { buffer(quarter, 1000 + it * 100) }
        storage.ready = true
        var before = 0
        val moved = ArrayList<Int>()
        while (before < late.size) {
            arena.advance()
            val now = late.count { it.texture === first.texture }
            if (now > before) moved += now - before
            before = now
            for ((index, buffer) in late.withIndex()) assertDrawn(buffer, 1000 + index * 100)
        }
        assertEquals(List(late.size * quarter / OpenGlTexelArena.SLICE) { OpenGlTexelArena.SLICE / quarter }, moved)
    }

    @Test
    fun `an unloaded buffer does not move in`() = scene {
        val filling = List(4) { buffer(quarter, it) }
        val gone = buffer(64, 1)
        val late = buffer(64, 2)
        gone.unload()
        grown(late, filling[0])
        assertEquals(OpenGlTexelArena.INITIAL, late.start)
        assertDrawn(late, 2)
    }
}
