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

import de.bixilon.kutil.observer.DataObserver

/** Observed values of one object that can [change] together: observers never see one of them new and another one old, and no lock is held while they run. */
class ObservedGroup {
    private val states = ThreadLocal.withInitial { State() }

    fun <V> observed(value: V): DataObserver<V> = Value(value)

    /** Runs [action], one at a time. The observers of what it changed are only told by the returned function, once the caller let go of its locks. */
    fun change(action: () -> Unit): () -> Unit {
        val state = states.get()
        val changes = LinkedHashMap<Value<*>, Any?>()
        state.collecting.addLast(changes)
        try {
            action()
        } finally {
            state.collecting.removeLast()
        }
        return { tellBatch(changes) }
    }

    private class State {
        val collecting = ArrayDeque<LinkedHashMap<Value<*>, Any?>>()
        val pending = LinkedHashMap<Value<*>, Any?>()
        var notifying = 0
    }

    private fun tellBatch(snapshot: Map<Value<*>, Any?>) {
        if (snapshot.isEmpty()) return
        val state = states.get()
        if (state.notifying > 0) {
            for ((value, changed) in snapshot) state.pending[value] = changed
            return
        }
        var batch = snapshot
        state.notifying++
        try {
            while (batch.isNotEmpty()) {
                for ((value, changed) in batch) value.notifySnapshot(changed)
                if (state.pending.isEmpty()) break
                batch = LinkedHashMap(state.pending)
                state.pending.clear()
            }
        } finally {
            state.notifying--
            if (state.notifying == 0) state.pending.clear()
        }
    }

    private inner class Value<V>(value: V) : DataObserver<V>(value) {

        override fun set(value: V): V {
            val state = states.get()
            val changes = state.collecting.lastOrNull()
            if (changes != null) {
                val previous = this.value
                if (previous == value) return value
                this.value = value
                changes[this] = value
                return previous
            }
            if (state.notifying > 0) {
                val previous = this.value
                if (previous == value) return value
                this.value = value
                state.pending[this] = value
                return previous
            }
            return super.set(value)
        }

        @Suppress("UNCHECKED_CAST")
        fun notifySnapshot(snapshot: Any?) {
            notify(snapshot as V)
        }
    }
}
