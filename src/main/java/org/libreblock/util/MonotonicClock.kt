/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

object MonotonicClock {
    private val start = System.nanoTime()
    @Volatile
    private var frozenNanos: Long? = null

    val nanos: Long get() = frozenNanos ?: (System.nanoTime() - start)
    val millis: Long get() = nanos / 1_000_000L

    fun freeze() {
        if (frozenNanos == null) frozenNanos = System.nanoTime() - start
    }

    fun unfreeze() {
        frozenNanos = null
    }
}
