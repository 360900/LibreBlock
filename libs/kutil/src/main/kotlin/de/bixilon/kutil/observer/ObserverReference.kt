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

package de.bixilon.kutil.observer

import de.bixilon.kutil.observer.ObserveUtil.invalid
import java.lang.ref.WeakReference

data class ObserverReference<C>(
    val reference: WeakReference<*>,
    val id: Int,
    val observer: C,
)

/** Calls every observer; one may add or remove others, also by a change that starts a round of its own. */
internal fun <T> MutableList<ObserverReference<(T) -> Unit>>.notify(value: T) {
    for (entry in toList()) {
        if (none { it === entry }) continue
        try {
            if (entry.reference.invalid) throw RemoveObserver()
            entry.observer(value)
        } catch (_: RemoveObserver) {
            removeIf { it === entry }
        } catch (exception: Throwable) {
            exception.printStackTrace()
        }
    }
}
