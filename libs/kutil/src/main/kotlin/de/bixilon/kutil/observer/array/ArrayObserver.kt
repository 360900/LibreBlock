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

import de.bixilon.kutil.observer.ObserverOwner.Companion.hold
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.observer.IllegalFieldError
import de.bixilon.kutil.observer.ObserveUtil.delegate
import de.bixilon.kutil.observer.ObserveUtil.invalid
import de.bixilon.kutil.observer.ObserverReference
import de.bixilon.kutil.observer.RemoveObserver
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty
import kotlin.reflect.KProperty0

open class ArrayObserver<V>(
    value: Array<V>,
    val lock: Lock = Lock.lock(),
) : ReadOnlyProperty<Any, ObservedArray<V>> {
    protected val observers: MutableList<ObserverReference<(ArrayChange<V>) -> Unit>> = mutableListOf()
    protected val value = ObservedArray(value)

    val id = AtomicInteger(0)

    init {
        this.value.addObserver {
            lock.lock()
            val iterator = observers.iterator()
            for ((reference, _, observer) in iterator) {
                if (reference.invalid) {
                    iterator.remove()
                    continue
                }
                try {
                    observer(it)
                } catch (_: RemoveObserver) {
                    iterator.remove()
                    continue
                } catch (exception: Throwable) {
                    exception.printStackTrace()
                }
            }
            lock.unlock()
        }
    }

    override fun getValue(thisRef: Any, property: KProperty<*>): ObservedArray<V> {
        return value
    }

    open operator fun plusAssign(observer: ObserverReference<(ArrayChange<V>) -> Unit>) {
        lock.lock()
        this.observers.removeIf { it.reference.invalid } // a value that never changes would keep them
        this.observers += observer
        lock.unlock()
    }


    open operator fun minusAssign(id: Int) {
        lock.lock()
        this.observers.removeIf { it.id == id }
        lock.unlock()
    }

    companion object {
        fun <V> observedArray(value: Array<V>): ArrayObserver<V> = ArrayObserver(value)

        @JvmName("observedArray1")
        fun <V> Array<V>.observedArray(): ArrayObserver<V> = observedArray(this)

        private val KProperty0<*>.observer: ReadOnlyProperty<*, *>?
            get() {
                val delegate = delegate
                if (delegate !is ReadOnlyProperty<*, *>) {
                    System.err.println("Can not get delegate for $this. Is it an observable property?")
                    return null
                }
                return delegate
            }

        fun <V> KProperty0<ObservedArray<V>>.observeArray(owner: Any, instant: Boolean = false, observer: (ArrayChange<V>) -> Unit): Int {
            val delegate = this.observer.nullCast<ArrayObserver<V>>() ?: throw IllegalFieldError(this)
            val reference = WeakReference(owner)
            val id = delegate.id.getAndIncrement()
            delegate += ObserverReference(reference, id, owner.hold(observer))
            if (instant) {
                observer(ArrayChange(delegate.value.unsafe.mapIndexed { index, value -> ArrayChange.Change(index, value) }))
            }
            return id
        }
    }
}
