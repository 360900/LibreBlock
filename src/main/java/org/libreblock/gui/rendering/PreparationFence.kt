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

package org.libreblock.gui.rendering

/** Keeps session preparations and resource reloads apart: a preparation reads the assets a reload replaces. [execute] runs a deferred render thread reload. */
class PreparationFence(private val execute: (() -> Unit) -> Unit) {
    private val lock = Object()
    private var busy = false
    private val deferred = ArrayList<() -> Unit>()

    /** Waits for a running preparation or reload; never on the render thread. */
    fun begin() = synchronized(lock) {
        while (busy) lock.wait()
        busy = true
    }

    fun end() {
        val deferred = synchronized(lock) {
            busy = false
            lock.notifyAll()
            deferred.toList().also { deferred.clear() }
        }
        for (action in deferred) execute { reload(action) }
    }

    /** A reload off the render thread: waits, then runs [action]. */
    fun exclusive(action: () -> Unit) {
        begin()
        try {
            action()
        } finally {
            end()
        }
    }

    /** A reload on the render thread, which a preparation needs: runs [action] now or once the fence is free. */
    fun reload(action: () -> Unit) {
        synchronized(lock) {
            if (busy) {
                deferred += action
                return
            }
            busy = true
        }
        try {
            action()
        } finally {
            end()
        }
    }
}
