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

package org.libreblock.gui.rendering.system.base.texture.skin

import java.util.Collections
import java.util.WeakHashMap
import kotlin.time.Duration

/** An expire-after-access cache, optionally bounded (least recently accessed entries are evicted first). Any access removes what expired, and [expireAll] does so without one. */
class ExpiringCache<K, V>(
    private val ttl: Duration,
    private val maximum: Int = Int.MAX_VALUE,
    private val clock: () -> Long = System::nanoTime,
) {
    private val entries = LinkedHashMap<K, Entry<V>>(16, 0.75f, true)

    init {
        synchronized(caches) { caches += this }
    }

    val size: Int @Synchronized get() = entries.size

    @Synchronized
    fun getOrPut(key: K, create: () -> V): V {
        val time = clock()
        cleanup(time)
        val entry = entries.getOrPut(key) { Entry(create(), time) }
        entry.access = time
        while (entries.size > maximum) entries.remove(entries.keys.first())
        return entry.value
    }

    @Synchronized
    operator fun get(key: K): V? {
        val time = clock()
        cleanup(time)
        return entries[key]?.apply { access = time }?.value
    }

    @Synchronized
    fun expire() = cleanup(clock())

    private fun cleanup(time: Long) {
        val ttl = ttl.inWholeNanoseconds
        val iterator = entries.values.iterator()
        while (iterator.hasNext()) {
            if (time - iterator.next().access < ttl) return // the others were accessed later
            iterator.remove()
        }
    }

    private class Entry<V>(val value: V, var access: Long)

    companion object {
        private val caches: MutableSet<ExpiringCache<*, *>> = Collections.newSetFromMap(WeakHashMap())

        /** Removes what expired in every cache. */
        fun expireAll() {
            for (cache in synchronized(caches) { caches.toList() }) cache.expire()
        }
    }
}
