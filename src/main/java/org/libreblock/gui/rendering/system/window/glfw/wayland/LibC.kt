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

package org.libreblock.gui.rendering.system.window.glfw.wayland

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.foreign.ValueLayout.JAVA_SHORT
import java.lang.invoke.MethodHandle

/** Pipes, waiting and shared memory, for the clipboard and [LibWayland]; needs no other library. */
internal object LibC {
    private val linker = Linker.nativeLinker()

    private fun function(name: String, result: MemoryLayout, vararg arguments: MemoryLayout): MethodHandle {
        return linker.downcallHandle(linker.defaultLookup().find(name).orElseThrow { UnsatisfiedLinkError(name) }, FunctionDescriptor.of(result, *arguments))
    }

    private val poll = linker.downcallHandle(
        linker.defaultLookup().find("poll").orElseThrow { UnsatisfiedLinkError("poll") }, FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT),
        Linker.Option.captureCallState("errno"),
    )
    private val pipe = function("pipe2", JAVA_INT, ADDRESS, JAVA_INT)
    private val read = function("read", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)
    private val close = function("close", JAVA_INT, JAVA_INT)
    private val write = function("write", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)
    private val memory by lazy { function("memfd_create", JAVA_INT, ADDRESS, JAVA_INT) }

    /** Whether [fd] has data, or its other end closed, within [timeout] ms. */
    fun readable(fd: Int, timeout: Int) = poll(fd, timeout) != 0

    /** What happened to [fd] within [timeout] ms, 0 for nothing; [CLOSED] is set once its other end closed, also while there is data left. */
    fun poll(fd: Int, timeout: Int): Int = Arena.ofConfined().use {
        val descriptor = it.allocate(8L, 4L)
        descriptor.set(JAVA_INT, 0L, fd)
        descriptor.set(JAVA_INT, 4L, POLLIN)
        val error = it.allocate(Linker.Option.captureStateLayout())
        val end = System.nanoTime() + timeout * 1_000_000L
        var left = timeout
        do {
            val count = poll.invokeWithArguments(error, descriptor, 1L, left) as Int
            val interrupted = count < 0 && error.get(JAVA_INT, 0L) == EINTR // by a signal, which says nothing about it
            if (interrupted && timeout > 0) left = ((end - System.nanoTime() + 999_999L) / 1_000_000L).toInt().coerceAtLeast(0)
        } while (interrupted)
        descriptor.get(JAVA_SHORT, 6L).toInt()
    }

    /** The reading and the writing end of a new pipe; null if the system gives none, as when too many files are open. */
    fun pipe(flags: Int = O_CLOEXEC): IntArray? = Arena.ofConfined().use {
        val ends = it.allocate(8L, 4L)
        if ((pipe.invokeWithArguments(ends, flags) as Int) != 0) return null
        intArrayOf(ends.get(JAVA_INT, 0L), ends.get(JAVA_INT, 4L))
    }

    /** A new file in memory with [content], for another process; null if the system gives none. */
    fun memory(name: String, content: IntArray): Int? = Arena.ofConfined().use {
        val bytes = it.allocateFrom(JAVA_INT, *content) // may fail, so before there is a file
        val file = memory.invokeWithArguments(it.allocateFrom(name), MFD_CLOEXEC) as Int
        if (file < 0) return null
        var written = 0L
        while (written < bytes.byteSize()) {
            val count = write.invokeWithArguments(file, bytes.asSlice(written), bytes.byteSize() - written) as Long
            if (count <= 0L) {
                close(file)
                return null
            }
            written += count
        }
        file
    }

    /** Writes [bytes], as long as somebody reads them, and closes [fd]. */
    fun write(fd: Int, bytes: ByteArray) = Arena.ofConfined().use {
        try {
            val segment = it.allocateFrom(JAVA_BYTE, *bytes)
            var written = 0L
            while (written < bytes.size) {
                val count = write.invokeWithArguments(fd, segment.asSlice(written), bytes.size - written) as Long
                if (count <= 0L) break
                written += count
            }
        } finally {
            close(fd)
        }
    }

    fun read(fd: Int, buffer: MemorySegment) = read.invokeWithArguments(fd, buffer, buffer.byteSize()) as Long
    fun close(fd: Int) = close.invokeWithArguments(fd) as Int
    fun bytes(segment: MemorySegment, size: Int): ByteArray = segment.asSlice(0L, size.toLong()).toArray(JAVA_BYTE)

    /** POLLHUP */
    const val CLOSED = 0x10
    private const val POLLIN = 1
    private const val EINTR = 4
    private const val O_CLOEXEC = 0x80000
    private const val MFD_CLOEXEC = 1
}
