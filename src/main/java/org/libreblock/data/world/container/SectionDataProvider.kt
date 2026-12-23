/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.container

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.lock.Lock
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.container.palette.ArraySectionStorage
import org.libreblock.data.world.container.palette.SectionStorage
import org.libreblock.data.world.positions.InSectionPosition

// Dump section: provider.joinToString(";") { it?.block?.identifier?.path ?: "" }
abstract class SectionDataProvider<T>(
    var lock: Lock?,
    val checkSize: Boolean = false,
) {
    @Volatile
    protected var data: SectionStorage<T>? = null
        private set
    var count: Int = 0
        private set

    /** Overrides the recounted value with a value the server sent. */
    protected fun setCount(value: Int) {
        count = value
    }
    val isEmpty get() = count == 0

    /** Bounds of the present entries. Removing one at their edge only marks them [stale]: the next read recounts, so clearing many entries does not scan the section for each. */
    @Volatile
    private var stale = false
    private var min = MIN
    private var max = MAX
    val minPosition: InSectionPosition get() = synchronized(this) { refreshBounds(); min }
    val maxPosition: InSectionPosition get() = synchronized(this) { refreshBounds(); max }


    /** Whether the storage keeps its entries when the count drops to 0. */
    protected open val keepsContent: Boolean get() = false

    protected abstract fun create(): SectionStorage<T>

    protected open fun wrap(data: Array<T?>): SectionStorage<T> = ArraySectionStorage(data)

    /** Whether [value] counts as a present entry of the section. */
    protected open fun isPresent(value: T?): Boolean = value != null

    @Suppress("UNCHECKED_CAST")
    open operator fun get(position: InSectionPosition): T? = data?.get(position.index)
    open operator fun get(x: Int, y: Int, z: Int) = this[InSectionPosition(x, y, z)]


    protected fun resetBounds() = synchronized(this) {
        min = MIN
        max = MAX
        stale = false
    }

    private fun refreshBounds() {
        if (!stale) return
        stale = false
        scan()
    }

    protected open fun recalculateSize() {
        if (data == null) {
            count = 0
            return
        }
        val count = synchronized(this) { stale = false; scan() }
        this.count = count
        if (count == 0 && !keepsContent) {
            store(null)
        }
    }

    /** Counts the present entries and finds their bounds */
    private fun scan(): Int {
        val data = data
        var count = 0

        var minX = ChunkSize.SECTION_MAX_X
        var minY = ChunkSize.SECTION_MAX_Y
        var minZ = ChunkSize.SECTION_MAX_Z

        var maxX = 0
        var maxY = 0
        var maxZ = 0

        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            if (data == null || !isPresent(data[index])) continue
            count++
            if (!checkSize) {
                continue
            }
            val (x, y, z) = InSectionPosition(index)

            if (x < minX) {
                minX = x
            }
            if (y < minY) {
                minY = y
            }
            if (z < minZ) {
                minZ = z
            }

            if (x > maxX) {
                maxX = x
            }
            if (y > maxY) {
                maxY = y
            }
            if (z > maxZ) {
                maxZ = z
            }
        }

        this.min = InSectionPosition(minX, minY, minZ)
        this.max = InSectionPosition(maxX, maxY, maxZ)
        return count
    }

    protected open fun recalculate() {
        recalculateSize()
    }


    open fun unsafeSet(position: InSectionPosition, value: T?): T? {
        var data = data
        val previous = data?.get(position.index)
        if (value == null && previous == null) {
            return null
        }
        val wasPresent = isPresent(previous)
        val nowPresent = isPresent(value)
        if (wasPresent != nowPresent) {
            count += if (nowPresent) 1 else -1
        }
        if (value == null && count == 0 && !keepsContent) {
            store(null)
            if (checkSize) resetBounds()
            return previous.unsafeCast()
        }
        if (data == null) data = create()
        store(data.with(position.index, value))

        if (checkSize && (nowPresent || wasPresent)) synchronized(this) {
            if (nowPresent) {
                if (min.x > position.x) min = min.with(x = position.x)
                if (min.y > position.y) min = min.with(y = position.y)
                if (min.z > position.z) min = min.with(z = position.z)

                if (max.x < position.x) max = max.with(x = position.x)
                if (max.y < position.y) max = max.with(y = position.y)
                if (max.z < position.z) max = max.with(z = position.z)
            } else if (position.x == min.x || position.y == min.y || position.z == min.z ||
                position.x == max.x || position.y == max.y || position.z == max.z) {
                stale = true
            }
        }
        return previous.unsafeCast()
    }

    operator fun set(x: Int, y: Int, z: Int, value: T?) = this.set(InSectionPosition(x, y, z), value)
    open operator fun set(position: InSectionPosition, value: T?): T? {
        lock?.lock()
        val previous = unsafeSet(position, value)
        lock?.unlock()
        return previous
    }


    fun setData(data: Array<T?>) {
        lock?.lock()
        assert(data.size == ChunkSize.BLOCKS_PER_SECTION) { "Size does not match!" }
        resetState()
        store(wrap(data))
        recalculate()
        lock?.unlock()
    }


    fun setData(data: SectionStorage<T>) {
        lock?.lock()
        resetState()
        store(data)
        recalculate()
        lock?.unlock()
    }

    /** [setData] of entries that are all null, without allocating them */
    fun setEmpty() {
        lock?.lock()
        resetState()
        store(null)
        resetBounds()
        recalculate()
        lock?.unlock()
    }


    private fun store(data: SectionStorage<T>?) {
        this.data = data
        entriesChanged()
    }

    /** Called after every change of the entries, also one in place */
    protected open fun entriesChanged() = Unit

    /** Takes over the entries, counts and bounds of [source], which later changes to it do not reach */
    protected fun copyData(source: SectionDataProvider<T>) {
        store(source.data?.copy())
        count = source.count
        val min: InSectionPosition
        val max: InSectionPosition
        synchronized(source) {
            source.refreshBounds()
            min = source.min
            max = source.max
        }
        synchronized(this) {
            this.min = min
            this.max = max
            stale = false
        }
    }

    /** Resets subclass state tied to the data that is about to be replaced or cleared. */
    protected open fun resetState() = Unit

    /** Called under the section lock before clearing; may return work to run after the lock is released. */
    protected open fun beforeClear(): (() -> Unit)? = null

    /** Clears the storage. Work returned by [beforeClear] runs after the lock is released, or is added to [defer] so a caller holding the lock can run it later. */
    fun clear(defer: MutableList<() -> Unit>? = null) {
        lock?.lock()
        val after = beforeClear()
        resetState()
        store(null)
        resetBounds()
        recalculate()
        lock?.unlock()
        if (after != null) {
            if (defer != null) defer += after else after.invoke()
        }
    }

    inline fun forEach(consumer: (position: InSectionPosition, value: T) -> Unit) {
        if (isEmpty) return

        val min = minPosition
        val max = maxPosition

        for (y in min.y..max.y) {
            for (z in min.z..max.z) {
                for (x in min.x..max.x) {
                    val position = InSectionPosition(x, y, z)
                    val value = this[position] ?: continue

                    consumer.invoke(position, value)
                }
            }
        }
    }

    private companion object {
        val MIN = InSectionPosition(ChunkSize.SECTION_MAX_X, ChunkSize.SECTION_MAX_Y, ChunkSize.SECTION_MAX_Z)
        val MAX = InSectionPosition(0, 0, 0)
    }
}
