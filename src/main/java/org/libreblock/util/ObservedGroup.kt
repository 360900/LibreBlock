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
    @Volatile
    private var changes: Changes? = null

    fun <V> observed(value: V): DataObserver<V> = Value(value)

    /** Runs [action], one at a time. The observers of what it changed are only told by the returned function, once the caller let go of its locks. */
    fun change(action: () -> Unit): () -> Unit {
        val changes = Changes(Thread.currentThread())
        this.changes = changes
        try {
            action()
        } finally {
            this.changes = null
        }
        return { for (value in changes.values) value.tellObservers() }
    }

    private class Changes(val thread: Thread) {
        val values = LinkedHashSet<Value<*>>()
    }

    private inner class Value<V>(value: V) : DataObserver<V>(value) {

        override fun set(value: V): V {
            val changes = changes?.takeIf { it.thread === Thread.currentThread() } ?: return super.set(value)
            val previous = this.value
            if (previous == value) return value
            this.value = value
            changes.values += this
            return previous
        }

        fun tellObservers() = tell()
    }
}
