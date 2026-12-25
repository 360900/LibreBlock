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

import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL15.glBindBuffer
import org.lwjgl.opengl.GL31.GL_COPY_WRITE_BUFFER
import java.nio.IntBuffer

/**
 * One buffer texture holding the texels of many [OpenGlArenaTexelBuffer]s, so terrain draws need no texture bind in between.
 * It grows over several frames, as Mesa clears new memory in the call that allocates it: [storage] makes the larger buffer, [SLICE] texels a frame are copied to it, then it takes over between two frames.
 * Until then what does not fit goes to small pages beside it, and moves over once there is room, [SLICE] texels a frame too. Nothing is allocated before something does not fit.
 */
class OpenGlTexelArena(private val system: OpenGlRenderSystem, private val storage: OpenGlTexelStorage = OpenGlTexelStorage(system)) {
    private var main: OpenGlTexelPage? = null
    private val pages = ArrayList<OpenGlTexelPage>()
    private val waiting = LinkedHashSet<OpenGlArenaTexelBuffer>()
    @Volatile private var next: Growth? = null
    val growing get() = next != null
    /** Buffers nobody wants any more, before they are there */
    private val dropped = ArrayList<OpenGlTexelStorage.Pending>()
    /** [main] may have room for what is [waiting] */
    private var room = false
    /** The texels of the largest buffer texture */
    private var limit = 0
    /** The texels a refused growth would have added: the next one asks for fewer */
    private var refused = Int.MAX_VALUE

    /** The next buffer, of [capacity] texels: those before [copied] are in it already */
    private class Growth(val capacity: Int) {
        var pending: OpenGlTexelStorage.Pending? = null
        var buffer = -1
        var copied = 0
    }

    /** Gives [buffer] a place; false if the GPU has none */
    fun place(buffer: OpenGlArenaTexelBuffer): Boolean {
        val main = main ?: create() ?: return false
        if (buffer.texels > limit) return false
        if (place(buffer, main)) return true
        if (next == null) next = growth(main, buffer.texels)
        if (pages.none { place(buffer, it) }) {
            val capacity = maxOf(PAGE.coerceAtMost(limit), buffer.texels)
            val page = OpenGlTexelPage(system, storage.create(bytes(capacity)) ?: return false, capacity)
            pages += page
            place(buffer, page)
        }
        waiting += buffer
        return true
    }

    private fun place(buffer: OpenGlArenaTexelBuffer, page: OpenGlTexelPage): Boolean {
        val start = page.allocator.allocate(buffer.texels)
        if (start < 0) return false
        buffer.place(page, start)
        return true
    }

    private fun growth(main: OpenGlTexelPage, size: Int): Growth? {
        val capacity = main.allocator.capacity
        var added = maxOf(capacity / 2, size).coerceAtMost(limit - capacity)
        if (added >= refused) added = refused / 2
        if (added < size || (refused != Int.MAX_VALUE && added < MIN_GROWTH)) return null
        return Growth(capacity + added)
    }

    fun free(buffer: OpenGlArenaTexelBuffer, page: OpenGlTexelPage, start: Int) {
        waiting -= buffer
        page.allocator.free(start, buffer.texels)
        if (page !== main && page.allocator.used == 0) {
            page.delete()
            pages -= page
        }
        if (page === main) room = true
        if (main?.allocator?.used == 0 && pages.isEmpty()) release()
    }

    fun upload(page: OpenGlTexelPage, start: Int, data: IntBuffer) {
        val position = data.position()
        page.upload(start, data)
        val next = next?.takeIf { page === main && start < it.copied } ?: return
        gl { glBindBuffer(GL_COPY_WRITE_BUFFER, next.buffer) }
        system.bufferSubData(GL_COPY_WRITE_BUFFER, start.toLong() * TexelBuffer.BYTES, data.position(position))
    }

    /** Between two frames: goes on with a growth */
    fun advance() {
        dropped.removeIf { pending -> pending.done.also { if (it) pending.take()?.let { buffer -> OpenGlTexelPage.delete(system, buffer) } } }
        val main = main ?: return
        val next = next ?: return settle(main)
        if (next.buffer < 0) {
            val pending = next.pending ?: storage.prepare(bytes(next.capacity)).also { next.pending = it }
            if (!pending.done) return
            next.buffer = pending.take() ?: return refuse(main, next)
        }
        val left = main.allocator.capacity - next.copied
        if (left > 0) {
            val count = minOf(left, SLICE)
            OpenGlTexelPage.copy(main.buffer, next.copied, next.buffer, next.copied, count)
            next.copied += count
            if (count < left) return
        }
        this.next = null
        main.replace(next.buffer, next.capacity)
        room = true
        settle(main)
    }

    /** Moves what is [waiting] to [main] while it has [room]: at least one, up to [SLICE] texels */
    private fun settle(main: OpenGlTexelPage) {
        if (!room) return
        var moved = 0
        for (buffer in waiting.toList()) {
            if (moved > 0 && moved + buffer.texels > SLICE) return
            if (move(buffer, main)) moved += buffer.texels
        }
        room = false
    }

    private fun move(buffer: OpenGlArenaTexelBuffer, main: OpenGlTexelPage): Boolean {
        val page = buffer.page ?: return false
        val start = buffer.start
        if (!place(buffer, main)) return false
        OpenGlTexelPage.copy(page.buffer, start, main.buffer, buffer.start, buffer.texels)
        free(buffer, page, start)
        return true
    }

    private fun refuse(main: OpenGlTexelPage, next: Growth) {
        refused = next.capacity - main.allocator.capacity
        this.next = null
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "The GPU has no memory for ${bytes(next.capacity) / (1024 * 1024)} MiB of terrain in one buffer" }
    }

    private fun create(): OpenGlTexelPage? {
        limit = storage.limit()
        val capacity = INITIAL.coerceAtMost(limit)
        return OpenGlTexelPage(system, storage.create(bytes(capacity)) ?: return null, capacity).also { main = it }
    }

    /** Frees everything once no texels are left */
    private fun release() {
        next?.let { next -> if (next.buffer >= 0) OpenGlTexelPage.delete(system, next.buffer) else next.pending?.let { dropped += it } }
        next = null
        refused = Int.MAX_VALUE
        room = false
        main?.delete()
        main = null
    }

    private fun bytes(texels: Int) = texels.toLong() * TexelBuffer.BYTES

    companion object {
        /** 32 MiB */
        const val INITIAL = 1 shl 21

        /** 16 MiB */
        const val PAGE = 1 shl 20

        /** 32 MiB: the most that is copied in a frame, an integrated GPU needs 2.5 ms */
        const val SLICE = 1 shl 21

        /** 8 MiB: a refused growth is tried again with half as much, down to this */
        const val MIN_GROWTH = 1 shl 19
    }
}
