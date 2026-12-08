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

package de.bixilon.kutil.collections.map

import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedSet
import de.bixilon.kutil.collections.map.creator.MapCreator.uMutableMapOf
import de.bixilon.kutil.concurrent.lock.LockUtil.acquired
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.RWLock
import java.util.function.BiConsumer
import java.util.function.BiFunction
import java.util.function.Function

open class LockMap<K, V>(
    open val unsafe: MutableMap<K, V> = uMutableMapOf(),
    @Transient val lock: RWLock = RWLock.rwlock(),
) : MutableMap<K, V> {
    override val size: Int
        get() = unsafe.size

    override fun containsKey(key: K) = lock.acquired { unsafe.containsKey(key) }
    override fun containsValue(value: V) = lock.acquired { unsafe.containsValue(value) }
    override fun get(key: K) = lock.acquired { unsafe[key] }

    override fun isEmpty() = unsafe.isEmpty()

    override val entries get() = lock.acquired { unsafe.entries.toSynchronizedSet() }
    override val keys get() = lock.acquired { unsafe.keys.toSynchronizedSet() }
    override val values get() = lock.acquired { unsafe.values.toSynchronizedSet() }

    override fun clear() = lock.locked { unsafe.clear() }
    override fun put(key: K, value: V) = lock.locked { unsafe.put(key, value) }
    override fun putAll(from: Map<out K, V>) = lock.locked { unsafe.putAll(from) }

    override fun remove(key: K) = lock.locked { unsafe.remove(key) }
    override fun remove(key: K, value: V) = lock.locked { unsafe.remove(key, value) }

    override fun replace(key: K, value: V) = lock.locked { unsafe.replace(key, value) }
    override fun replace(key: K, oldValue: V, newValue: V) = lock.locked { unsafe.replace(key, oldValue, newValue) }


    override fun hashCode() = lock.acquired { unsafe.hashCode() }
    override fun toString() = lock.acquired { unsafe.toString() }
    override fun equals(other: Any?) = lock.acquired { unsafe == other }


    override fun putIfAbsent(key: K, value: V) = lock.locked { unsafe.putIfAbsent(key, value) }
    override fun forEach(action: BiConsumer<in K, in V>) = lock.acquired { unsafe.forEach(action) }

    override fun getOrDefault(key: K, defaultValue: V) = lock.acquired { unsafe.getOrDefault(key, defaultValue) }

    override fun replaceAll(function: BiFunction<in K, in V, out V>) = lock.locked { unsafe.replaceAll(function) }

    override fun compute(key: K, remappingFunction: BiFunction<in K, in V?, out V?>) = lock.acquired { unsafe.compute(key, remappingFunction) }
    override fun computeIfAbsent(key: K, mappingFunction: Function<in K, out V>) = lock.acquired { unsafe.computeIfAbsent(key, mappingFunction) }
    override fun computeIfPresent(key: K, remappingFunction: BiFunction<in K, in V & Any, out V?>) = lock.acquired { unsafe.computeIfPresent(key, remappingFunction) }

    override fun merge(key: K, value: V & Any, remappingFunction: BiFunction<in V & Any, in V & Any, out V?>) = lock.locked { unsafe.merge(key, value, remappingFunction) }

    fun synchronizedGetOrPut(key: K, defaultValue: () -> V): V = lock.locked {
        var value = unsafe[key]
        if (value != null) return value
        value = defaultValue()
        unsafe[key] = value
        return value
    }

    @Deprecated("Use explicit synchronized!", ReplaceWith("synchronizedGetOrPut(key, defaultValue)"))
    fun getOrPut(key: K, defaultValue: () -> V) = synchronizedGetOrPut(key, defaultValue)
}
