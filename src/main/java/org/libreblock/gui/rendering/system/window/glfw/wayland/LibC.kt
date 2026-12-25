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
import java.lang.invoke.MethodHandle

/** Pipes and waiting, for the clipboard and [LibWayland]; needs no other library. */
internal object LibC {
    private val linker = Linker.nativeLinker()

    private fun function(name: String, result: MemoryLayout, vararg arguments: MemoryLayout): MethodHandle {
        return linker.downcallHandle(linker.defaultLookup().find(name).orElseThrow { UnsatisfiedLinkError(name) }, FunctionDescriptor.of(result, *arguments))
    }

    private val poll = function("poll", JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT)
    private val pipe = function("pipe2", JAVA_INT, ADDRESS, JAVA_INT)
    private val read = function("read", JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG)
    private val close = function("close", JAVA_INT, JAVA_INT)

    /** Whether [fd] has data, or its other end closed, within [timeout] ms. */
    fun readable(fd: Int, timeout: Int): Boolean = Arena.ofConfined().use {
        val descriptor = it.allocate(8L, 4L)
        descriptor.set(JAVA_INT, 0L, fd)
        descriptor.set(JAVA_INT, 4L, POLLIN)
        (poll.invokeWithArguments(descriptor, 1L, timeout) as Int) > 0
    }

    /** The reading and the writing end of a new pipe; null if the system gives none, as when too many files are open. */
    fun pipe(flags: Int = O_CLOEXEC): IntArray? = Arena.ofConfined().use {
        val ends = it.allocate(8L, 4L)
        if ((pipe.invokeWithArguments(ends, flags) as Int) != 0) return null
        intArrayOf(ends.get(JAVA_INT, 0L), ends.get(JAVA_INT, 4L))
    }

    fun read(fd: Int, buffer: MemorySegment) = read.invokeWithArguments(fd, buffer, buffer.byteSize()) as Long
    fun close(fd: Int) = close.invokeWithArguments(fd) as Int
    fun bytes(segment: MemorySegment, size: Int): ByteArray = segment.asSlice(0L, size.toLong()).toArray(JAVA_BYTE)

    private const val POLLIN = 1
    private const val O_CLOEXEC = 0x80000
}
