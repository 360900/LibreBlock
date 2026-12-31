/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.container.palette

import java.util.IdentityHashMap

/** Storage of the entries of a section; [with] returns the storage that holds the change, which readers of the previous one never see half done */
interface SectionStorage<T> {
    operator fun get(index: Int): T?

    fun with(index: Int, value: T?): SectionStorage<T>

    /** A storage of the same entries that later changes to this one do not reach */
    fun copy(): SectionStorage<T>
}

class ArraySectionStorage<T>(val array: Array<T?>) : SectionStorage<T> {
    override fun get(index: Int) = array[index]

    override fun with(index: Int, value: T?): SectionStorage<T> {
        array[index] = value
        return this
    }

    override fun copy() = ArraySectionStorage(array.copyOf())
}

/**
 * [size] entries kept as indices into [palette] (identity), [bits] (0, 1, 2, 4, 8 or 16) per entry packed into longs; with 0 bits every entry is the first palette entry.
 * Writing a value that the palette holds changes this array in place; any other value gives a new array (palette entries no entry uses are dropped first), so a concurrent reader never sees an index its palette does not have.
 */
class PalettedArray<T> private constructor(
    private val palette: Array<Any?>,
    val bits: Int,
    private val data: LongArray?,
    val size: Int,
) : SectionStorage<T> {
    private val shift = Integer.numberOfTrailingZeros(bits)
    private val perLong = 6 - shift
    private val indexMask = (1 shl perLong) - 1
    private val mask = (1 shl bits) - 1

    val paletteSize get() = palette.size

    /** Whether this was read with a palette that has no entry 0. */
    val unpaletted get() = palette.firstOrNull() === NO_ENTRY

    private fun id(index: Int): Int {
        val data = data ?: return 0
        return (data[index ushr perLong] ushr ((index and indexMask) shl shift)).toInt() and mask
    }

    private fun entry(index: Int): Any? = palette[id(index)]

    @Suppress("UNCHECKED_CAST")
    override operator fun get(index: Int): T? {
        val entry = entry(index)
        if (entry === INVALID || entry === NO_ENTRY) return null
        return entry as T?
    }

    @Suppress("UNCHECKED_CAST")
    fun getOrThrow(index: Int): T? {
        val entry = entry(index)
        if (entry === INVALID || entry === NO_ENTRY) throw NullPointerException("Can not get entry at $index")
        return entry as T?
    }

    private fun write(index: Int, id: Int) {
        val data = data!!
        val word = index ushr perLong
        val offset = (index and indexMask) shl shift
        data[word] = (data[word] and (mask.toLong() shl offset).inv()) or (id.toLong() shl offset)
    }

    override fun with(index: Int, value: T?): PalettedArray<T> {
        for (id in palette.indices) {
            if (palette[id] !== value) continue
            if (data != null) write(index, id)
            return this
        }
        val uses = IntArray(palette.size)
        for (entry in 0 until size) uses[id(entry)]++
        uses[id(index)]--
        val ids = IntArray(palette.size)
        val entries = ArrayList<Any?>(palette.size + 1)
        for (id in palette.indices) {
            if (uses[id] == 0) continue
            ids[id] = entries.size
            entries += palette[id]
        }
        val added = entries.size
        entries += value
        val result = PalettedArray<T>(entries.toTypedArray(), bits(entries.size), size)
        if (result.data != null) for (entry in 0 until size) result.write(entry, if (entry == index) added else ids[id(entry)])
        return result
    }

    override fun copy() = PalettedArray<T>(palette, bits, data?.copyOf(), size)

    private constructor(palette: Array<Any?>, bits: Int, size: Int) : this(palette, bits, if (bits == 0) null else LongArray((size shl Integer.numberOfTrailingZeros(bits)) ushr 6), size)

    companion object {
        internal val INVALID = Any()
        internal val NO_ENTRY = Any()
        private const val LINEAR = 16
        private val IDS = ThreadLocal.withInitial { IntArray(0) }

        fun bits(entries: Int) = when {
            entries <= 1 -> 0
            entries <= 2 -> 1
            entries <= 4 -> 2
            entries <= 16 -> 4
            entries <= 256 -> 8
            else -> 16
        }

        fun <T> empty(size: Int): PalettedArray<T> = PalettedArray(arrayOf(null), 0, size)

        fun <T> of(array: Array<T?>): PalettedArray<T> {
            var ids = IDS.get() // may be longer than the array
            if (ids.size < array.size) ids = IntArray(array.size).also { IDS.set(it) }
            val palette = ArrayList<Any?>()
            var lookup: IdentityHashMap<Any?, Int>? = null
            var last: Any? = null
            var lastId = -1
            for ((index, value) in array.withIndex()) {
                if (lastId < 0 || value !== last) {
                    lastId = if (lookup != null) lookup[value] ?: -1 else palette.indexOfIdentity(value)
                    if (lastId < 0) {
                        lastId = palette.size
                        palette += value
                        lookup?.put(value, lastId)
                        if (lookup == null && palette.size > LINEAR) lookup = IdentityHashMap<Any?, Int>().apply { palette.forEachIndexed { id, entry -> put(entry, id) } }
                    }
                    last = value
                }
                ids[index] = lastId
            }
            val result = PalettedArray<T>(palette.toTypedArray(), bits(palette.size), array.size)
            if (result.data != null) for (index in array.indices) result.write(index, ids[index])
            return result
        }

        private fun List<Any?>.indexOfIdentity(value: Any?): Int {
            for (index in indices) if (this[index] === value) return index
            return -1
        }
    }
}
