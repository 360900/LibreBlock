/*
 * KUtil
 * Copyright (C) 2021-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.observer

import java.lang.ref.WeakReference
import java.util.Collections

/**
 * Owns its observers, so observables only reference them weakly.
 * Without this, an observer capturing its owner keeps the owner alive as long as the observable lives.
 */
interface ObserverOwner {
    val heldObservers: MutableCollection<Any>

    companion object {
        fun holder(): MutableCollection<Any> = Collections.synchronizedList(ArrayList())

        internal fun <T> Any.hold(observer: (T) -> Unit): (T) -> Unit {
            if (this !is ObserverOwner) return observer
            heldObservers += observer
            val weak = WeakReference(observer)
            return { weak.get()?.invoke(it) ?: throw RemoveObserver() }
        }
    }
}
