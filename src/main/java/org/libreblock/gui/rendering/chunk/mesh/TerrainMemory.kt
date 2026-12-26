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

package org.libreblock.gui.rendering.chunk.mesh

import com.sun.management.HotSpotDiagnosticMXBean
import org.libreblock.util.collections.MemoryOptions
import java.lang.management.ManagementFactory
import java.nio.IntBuffer

/** A section whose mesh does not fit into the memory that is left. */
class TerrainMemoryError(message: String) : OutOfMemoryError(message)

/**
 * Stops the build of a section with far more geometry than the game has, before it takes the memory of the other threads: an exhausted heap fails any of them.
 * [free] is what is left of the heap with its garbage, [collected] without it; null if that can not be told.
 */
class TerrainMemory(
    private val reserve: Long = Runtime.getRuntime().maxMemory() / RESERVE,
    private val free: () -> Long = ::unused,
    private val collected: () -> Long? = ::collect,
) {
    /** [array] with at least [needed] entries: twice as many as it had, or some more than [needed] where that is too much. */
    fun grow(array: IntArray, needed: Long, first: Int) = if (array.size >= needed) array else grow(array.size, needed, first) { array.copyOf(it) }

    fun grow(array: FloatArray, needed: Long, first: Int) = if (array.size >= needed) array else grow(array.size, needed, first) { array.copyOf(it) }

    private inline fun <T> grow(size: Int, needed: Long, first: Int, crossinline copy: (Int) -> T): T {
        if (needed > MAX_SIZE) fail(needed * Int.SIZE_BYTES)
        return large(minOf(maxOf(size * 2L, needed, first.toLong()), MAX_SIZE), minOf(needed + needed / 4, MAX_SIZE)) { copy(it.toInt()) }
    }

    /**
     * Runs [allocate], which takes [ints] entries of four bytes in total, or [least] if there is no room for them.
     * One large allocation at a time, so that each sees what the others took.
     */
    fun <T> large(ints: Long, least: Long = ints, allocate: (Long) -> T): T {
        if (ints < LARGE) return allocate(ints)
        synchronized(this) {
            var room = free() - reserve
            if (room < ints * Int.SIZE_BYTES) room = collected()?.minus(reserve) ?: Long.MAX_VALUE
            val fitting = if (room >= ints * Int.SIZE_BYTES) ints else minOf(ints, least)
            if (room < fitting * Int.SIZE_BYTES) fail(fitting * Int.SIZE_BYTES)
            try {
                return allocate(fitting)
            } catch (_: OutOfMemoryError) {
                fail(fitting * Int.SIZE_BYTES)
            }
        }
    }

    /** A buffer outside of the heap for a finished mesh of [ints] entries */
    fun native(ints: Long): IntBuffer {
        if (ints > MAX_SIZE) fail(ints * Int.SIZE_BYTES)
        try {
            return MemoryOptions.allocateInt(ints.toInt())
        } catch (_: OutOfMemoryError) {
            fail(ints * Int.SIZE_BYTES)
        }
    }

    private fun fail(bytes: Long): Nothing = throw TerrainMemoryError("The terrain does not fit into the memory: ${bytes shr 20} MiB more for one section")

    companion object {
        /** Entries that only the mesh of an extremely detailed section has: 16 MiB, half a million faces */
        const val LARGE = 4 shl 20

        /** The most entries of an array */
        private const val MAX_SIZE = Int.MAX_VALUE - 8L

        /** The part of the heap that stays free for the other threads, which would fail without it */
        private const val RESERVE = 32

        /** The one of this process */
        val heap = TerrainMemory()

        private fun unused() = Runtime.getRuntime().let { it.maxMemory() - it.totalMemory() + it.freeMemory() }

        private val EXPLICIT by lazy { runCatching { ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean::class.java).getVMOption("DisableExplicitGC").value != "true" }.getOrDefault(false) }

        private fun collect(): Long? {
            if (!EXPLICIT) return null
            System.gc()
            return unused()
        }
    }
}
