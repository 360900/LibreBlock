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
    private val open by lazy { function("open", JAVA_INT, ADDRESS, JAVA_INT) }
    private val event by lazy { function("eventfd", JAVA_INT, JAVA_INT, JAVA_INT) }
    private val signalEvent by lazy { function("eventfd_write", JAVA_INT, JAVA_INT, JAVA_LONG) }
    private val clearEvent by lazy { function("eventfd_read", JAVA_INT, JAVA_INT, ADDRESS) }

    /** Whether [fd] has data, or its other end closed, within [timeout] ms. */
    fun readable(fd: Int, timeout: Int) = poll(fd, timeout) != 0

    /**
     * What happened to [fd], also returning when [wake] is readable. 0 for nothing on [fd], [CLOSED] once its other end closed.
     * A negative [timeout] waits until something happens.
     */
    fun poll(fd: Int, timeout: Int, wake: Int = -1, events: Int = READABLE): Int = Arena.ofConfined().use {
        val size = if (wake < 0) 1L else 2L
        val descriptor = it.allocate(8L * size, 4L)
        descriptor.set(JAVA_INT, 0L, fd)
        descriptor.set(JAVA_SHORT, 4L, events.toShort())
        if (wake >= 0) {
            descriptor.set(JAVA_INT, 8L, wake)
            descriptor.set(JAVA_SHORT, 12L, READABLE.toShort())
        }
        val error = it.allocate(Linker.Option.captureStateLayout())
        val end = System.nanoTime() + timeout * 1_000_000L
        var left = timeout
        do {
            val count = poll.invokeWithArguments(error, descriptor, size, left) as Int
            val interrupted = count < 0 && error.get(JAVA_INT, 0L) == EINTR // by a signal, which says nothing about it
            if (interrupted && timeout > 0) left = ((end - System.nanoTime() + 999_999L) / 1_000_000L).toInt().coerceAtLeast(0)
        } while (interrupted)
        descriptor.get(JAVA_SHORT, 6L).toInt()
    }

    /** Pins a Linux path without opening the device it names. */
    fun openPath(path: String): Int = Arena.ofConfined().use { open.invokeWithArguments(it.allocateFrom(path), O_PATH or O_CLOEXEC) as Int }

    fun event(): Int = (event.invokeWithArguments(0, O_CLOEXEC or O_NONBLOCK) as Int).also { check(it >= 0) { "No event descriptor" } }
    fun signalEvent(fd: Int) { signalEvent.invokeWithArguments(fd, 1L) }
    fun clearEvent(fd: Int) { Arena.ofConfined().use { clearEvent.invokeWithArguments(fd, it.allocate(JAVA_LONG)) } }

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
    const val READABLE = 1
    const val WRITABLE = 4
    private const val EINTR = 4
    private const val O_NONBLOCK = 0x800
    private const val O_CLOEXEC = 0x80000
    private const val O_PATH = 0x200000
    private const val MFD_CLOEXEC = 1
}
