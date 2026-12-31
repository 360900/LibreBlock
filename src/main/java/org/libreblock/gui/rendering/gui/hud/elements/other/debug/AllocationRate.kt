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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import java.lang.management.ManagementFactory
import kotlin.math.roundToLong

/** Allocation rate of spec ui/debug-overlay, Behavior 4.4. */
class AllocationRate {
    var bytesPerSecond = 0L
        private set
    private var time = -1L
    private var used = 0L
    private var collections = 0L

    private fun due(now: Long) = time < 0 || now - time >= 500

    fun sample(now: Long, used: Long, collections: Long) {
        if (!due(now)) return
        if (time >= 0 && collections == this.collections) bytesPerSecond = ((used - this.used) * 1000.0 / (now - time)).roundToLong()
        time = now
        this.used = used
        this.collections = collections
    }

    fun sample() {
        val now = System.currentTimeMillis()
        if (!due(now)) return // most ticks: the collectors are not asked
        val runtime = Runtime.getRuntime()
        sample(now, runtime.totalMemory() - runtime.freeMemory(), ManagementFactory.getGarbageCollectorMXBeans().sumOf { it.collectionCount.coerceAtLeast(0) })
    }
}
