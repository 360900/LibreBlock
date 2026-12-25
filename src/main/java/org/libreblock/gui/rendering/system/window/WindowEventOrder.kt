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


package org.libreblock.gui.rendering.system.window

import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Keeps window events in arrival order: one raised off the window thread waits for that thread, and no later event overtakes it.
 * [prepare] starts what an event needs and tells when it is there, null for nothing; until then the event and all later ones wait.
 */
class WindowEventOrder<E>(private val prepare: (E) -> (() -> Boolean)? = { null }, private val dispatch: (E) -> Boolean) {
    private val waiting = ConcurrentLinkedQueue<E>()

    /** Whether the first waiting event can go, once it was prepared. */
    private var ready: (() -> Boolean)? = null

    /** An event raised on another thread. */
    fun defer(event: E) {
        waiting += event
    }

    /** Window thread: dispatches the waiting events up to the first that is not ready. */
    fun flush() {
        while (true) {
            val event = waiting.peek() ?: return
            val ready = ready ?: prepare(event)
            if (ready != null && !ready()) {
                this.ready = ready
                return
            }
            this.ready = null
            waiting.remove()
            dispatch(event)
        }
    }

    /** An event raised on the window thread; false when it has to wait. */
    fun fire(event: E): Boolean {
        flush()
        if (waiting.isEmpty()) {
            val ready = prepare(event)
            if (ready == null || ready()) return dispatch(event)
            this.ready = ready
        }
        waiting += event
        return false
    }

    /** An event that never waits for a held one. */
    fun pass(event: E): Boolean {
        flush()
        return dispatch(event)
    }
}
