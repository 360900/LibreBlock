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

package org.libreblock.util.observer

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.ObserverReference
import de.bixilon.kutil.observer.array.ArrayObserver
import de.bixilon.kutil.observer.list.ListObserver
import de.bixilon.kutil.observer.map.MapObserver
import de.bixilon.kutil.observer.set.SetObserver
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference
import kotlin.test.assertEquals

/** What an ended session observed must not stay in an observable that outlives it and never changes, like a setting. */
class DeadObserversTest {
    private val alive = Any()

    private fun observers(observable: Any): MutableList<*> {
        var type: Class<*>? = observable::class.java
        while (type != null) {
            type.declaredFields.firstOrNull { it.name == "observers" }?.let { it.isAccessible = true; return it.get(observable) as MutableList<*> }
            type = type.superclass
        }
        throw IllegalStateException("No observers in $observable")
    }

    private fun check(observable: Any, add: (ObserverReference<(Any?) -> Unit>) -> Unit) {
        add(ObserverReference(WeakReference(alive), 0) {})
        for (id in 1..10) add(ObserverReference(WeakReference<Any>(null), id) {})
        add(ObserverReference(WeakReference(alive), 11) {})
        assertEquals(listOf(0, 11), observers(observable).map { (it as ObserverReference<*>).id })
    }

    @Test
    fun `value`() = DataObserver(1).let { observer -> check(observer) { observer += ObserverReference(it.reference, it.id) { _ -> } } }

    @Test
    fun `list`() = ListObserver(mutableListOf<Int>()).let { observer -> check(observer) { observer += ObserverReference(it.reference, it.id) { _ -> } } }

    @Test
    fun `set`() = SetObserver(mutableSetOf<Int>()).let { observer -> check(observer) { observer += ObserverReference(it.reference, it.id) { _ -> } } }

    @Test
    fun `map`() = MapObserver(mutableMapOf<Int, Int>()).let { observer -> check(observer) { observer += ObserverReference(it.reference, it.id) { _ -> } } }

    @Test
    fun `array`() = ArrayObserver(arrayOf(1)).let { observer -> check(observer) { observer += ObserverReference(it.reference, it.id) { _ -> } } }
}
