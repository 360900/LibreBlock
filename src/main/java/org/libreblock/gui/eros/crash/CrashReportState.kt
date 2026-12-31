/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.eros.crash

/** The one guard of all crashes: whatever fails while the first one is handled makes no second report. */
object CrashReportState {
    @Volatile
    var crashed = false
        private set
    private var owner: Thread? = null

    /** Whether the caller is the first to crash. */
    @Synchronized
    fun begin(): Boolean {
        if (crashed) return false
        crashed = true
        owner = Thread.currentThread()
        return true
    }

    /** Whether the calling thread handles the crash. */
    val own: Boolean
        @Synchronized get() = crashed && owner === Thread.currentThread()
}
