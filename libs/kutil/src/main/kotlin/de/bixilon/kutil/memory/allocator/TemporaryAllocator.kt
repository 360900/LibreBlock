/*
 * Minosoft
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

package de.bixilon.kutil.memory.allocator

import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantLock
import java.lang.ref.WeakReference


abstract class TemporaryAllocator<T>(limit: Int = MAX_REFERENCES) {
    private val lock = ReentrantLock()
    private val list: Array<WeakReference<T>?> = arrayOfNulls(limit)
    private var size = 0

    private fun slice(index: Int, count: Int) {
        if (count == 0) return
        this.size -= count
        list.fill(null, index, index + count)

        val left = this.size - index
        if (left > 0 && index + count < list.size) {
            System.arraycopy(list, index + count, list, index, left)
        }
    }

    private fun cleanup() {
        if (size <= 10) return
        lock.lock()

        var index = -1
        var slice = 0
        while (true) {
            if (++index >= this.size) break
            val reference = list[index] ?: break
            if (reference.get() == null) {
                slice++
                continue
            }
            slice(index - slice, slice)
            index -= slice
            slice = 0
        }
        slice(index - slice, slice)
        lock.unlock()
    }

    fun free(array: T) = lock.locked {
        cleanup()
        if (size >= list.size) return@locked

        System.arraycopy(list, 0, list, 1, size)
        list[0] = WeakReference(array) // TODO: reuse them?
        size++
    }

    private fun find(size: Int): T? {
        if (this.size <= 0) return null
        lock.lock()

        var array: T? = null

        var index = -1
        var slice = 0
        while (true) {
            if (++index >= this.size) break
            val reference = list[index] ?: break
            val element = reference.get()
            if (element == null) {
                slice++
                continue
            }
            val fits = getSize(element) >= size
            if (fits) {
                slice(index - slice, slice + 1)
            } else {
                slice(index - slice, slice)
            }
            index -= slice
            slice = 0

            if (!fits) continue

            array = element
            break
        }

        slice(index - slice, slice)

        lock.unlock()

        return array
    }

    fun allocate(size: Int): T {
        val array = find(size)
        if (array != null) return array

        // println("Allocating array of size $size")

        return create(size)
    }

    protected abstract fun getSize(value: T): Int

    protected abstract fun create(size: Int): T


    companion object {
        const val MAX_REFERENCES = 1 shl 6
    }
}
