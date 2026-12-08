/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.observer.array

import de.bixilon.kutil.exception.Broken

class ObservedArray<V>(val unsafe: Array<V>) : List<V> {
    private val observer: MutableList<(ArrayChange<V>) -> Unit> = mutableListOf()
    override val size: Int get() = unsafe.size


    fun addObserver(observer: (ArrayChange<V>) -> Unit) {
        this.observer += observer
    }

    private fun notifyObservers(change: ArrayChange<V>) {
        for (observer in observer) {
            observer.invoke(change)
        }
    }

    override fun contains(element: V): Boolean {
        return unsafe.contains(element)
    }

    override fun get(index: Int): V {
        return unsafe[index]
    }

    override fun indexOf(element: V): Int {
        return unsafe.indexOf(element)
    }

    override fun isEmpty(): Boolean {
        return unsafe.isEmpty()
    }

    override fun iterator(): Iterator<V> {
        return unsafe.iterator()
    }


    override fun lastIndexOf(element: V): Int {
        return unsafe.lastIndexOf(element)
    }

    override fun containsAll(elements: Collection<V>) = Broken("Array")
    override fun listIterator() = Broken("Array")
    override fun listIterator(index: Int) = Broken("Array")
    override fun subList(fromIndex: Int, toIndex: Int) = Broken("Array")


    operator fun set(index: Int, element: V) {
        unsafe[index] = element
        notifyObservers(ArrayChange(listOf(ArrayChange.Change(index, element))))
    }

    override fun toString(): String {
        return unsafe.toString()
    }

    override fun hashCode(): Int {
        return unsafe.contentHashCode()
    }

    override fun equals(other: Any?): Boolean {
        if (other is Array<*>) {
            return unsafe.contentEquals(other)
        }
        if (other is ObservedArray<*>) {
            return unsafe.contentEquals(other.unsafe)
        }
        return false
    }
}
