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
import de.bixilon.kutil.observer.RemoveObserver
import de.bixilon.kutil.observer.array.ArrayObserver
import de.bixilon.kutil.observer.list.ListObserver
import de.bixilon.kutil.observer.map.MapObserver
import de.bixilon.kutil.observer.set.SetObserver
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals

/** An observer that changes the value again, like one that closes its connection, while others leave. */
class ObserverRoundTest {
    private val alive = Any()

    /** [change] sets the value for the given time; [add] registers an observer. */
    private fun check(add: (ObserverReference<() -> Unit>) -> Unit, change: (Int) -> Unit) {
        val called = mutableListOf<String>()
        var round = 0
        add(ObserverReference(WeakReference(alive), 0) { if (++round == 1) change(2) })
        add(ObserverReference(WeakReference(alive), 1) { called += "leaving"; throw RemoveObserver() })
        add(ObserverReference(WeakReference(alive), 2) { called += "staying" })

        change(1)
        assertEquals(listOf("leaving", "staying", "staying"), called)

        val other = CompletableFuture.runAsync { add(ObserverReference(WeakReference(alive), 3) { called += "late" }) }
        other.get(5, TimeUnit.SECONDS) // the round is over for other threads, too
        change(3)
        assertEquals(listOf("staying", "late"), called.drop(3))
    }

    @Test
    fun `value`() = DataObserver(0).let { observer -> check({ observer += ObserverReference(it.reference, it.id) { _ -> it.observer() } }) { observer.set(it) } }

    @Test
    fun `list`() {
        val observer = ListObserver(mutableListOf<Int>())
        val holder = object { val list by observer }
        check({ observer += ObserverReference(it.reference, it.id) { _ -> it.observer() } }) { holder.list += it }
    }

    @Test
    fun `set`() {
        val observer = SetObserver(mutableSetOf<Int>())
        val holder = object { val set by observer }
        check({ observer += ObserverReference(it.reference, it.id) { _ -> it.observer() } }) { holder.set += it }
    }

    @Test
    fun `map`() {
        val observer = MapObserver(mutableMapOf<Int, Int>())
        val holder = object { val map by observer }
        check({ observer += ObserverReference(it.reference, it.id) { _ -> it.observer() } }) { holder.map[it] = it }
    }

    @Test
    fun `array`() {
        val observer = ArrayObserver(arrayOf(0))
        val holder = object { val array by observer }
        check({ observer += ObserverReference(it.reference, it.id) { _ -> it.observer() } }) { holder.array[0] = it }
    }
}
