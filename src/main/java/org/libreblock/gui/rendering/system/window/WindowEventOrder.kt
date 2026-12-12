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

/** Keeps window events in arrival order (ui/controls 4): one raised off the window thread waits for that thread, and no later event overtakes it. */
class WindowEventOrder<E>(private val dispatch: (E) -> Boolean) {
    private val waiting = ConcurrentLinkedQueue<E>()

    /** An event raised on another thread. */
    fun defer(event: E) {
        waiting += event
    }

    /** Window thread: dispatches the waiting events. */
    fun flush() {
        while (true) dispatch(waiting.poll() ?: break)
    }

    /** An event raised on the window thread. */
    fun fire(event: E): Boolean {
        flush()
        return dispatch(event)
    }
}
