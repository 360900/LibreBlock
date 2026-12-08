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

package org.libreblock.util

import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.ObserverOwner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch

internal class LeakTest {

    private fun WeakReference<*>.awaitCollected() {
        for (i in 0 until 50) {
            if (get() == null) return
            System.gc()
            Thread.sleep(20)
        }
        assertNull(get())
    }

    private class Global {
        var value by observed(0)
    }

    private class Owner(global: Global) : ObserverOwner {
        override val heldObservers = ObserverOwner.holder()
        var received = 0

        init {
            global::value.observe(this) { received = it }
        }
    }

    @Test
    fun `observer owner is collectable while observable lives`() {
        val global = Global()
        var owner: Owner? = Owner(global)
        global.value = 1
        assertEquals(1, owner!!.received)

        val reference = WeakReference(owner)
        owner = null
        reference.awaitCollected()
        global.value = 2
    }

    private fun ThreadPool.run(done: CountDownLatch): WeakReference<Any> {
        val payload = Any()
        this += Runnable { payload.hashCode(); done.countDown() }
        return WeakReference(payload)
    }

    @Test
    fun `thread pool does not retain finished tasks`() {
        val pool = ThreadPool(1, "LeakTest#%d")
        val done = CountDownLatch(1)
        val reference = pool.run(done)
        done.await()
        reference.awaitCollected()
        pool.shutdown()
    }
}
