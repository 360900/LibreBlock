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

package org.libreblock.util.system

import com.sun.management.GarbageCollectionNotificationInfo
import com.sun.management.HotSpotDiagnosticMXBean
import com.sun.management.VMOption
import java.lang.management.ManagementFactory
import javax.management.NotificationEmitter
import javax.management.openmbean.CompositeData

/**
 * ZGC fills most of the heap limit, a quarter of the memory, before it collects, and textures of earlier joins are freed only then.
 * A soft limit makes it collect earlier. It follows what is in use: ZGC collects without a break while more than the limit is.
 */
object SoftHeapLimit {
    private const val COLLECTOR = "ZGC Major Cycles"
    private const val POOL = "ZGC Old Generation"
    private const val SOFT = "SoftMaxHeapSize"
    private const val MAX = "MaxHeapSize"
    private const val MIN = 1L shl 30

    /** Twice what is [live], at least 1 GiB, and 90 % of the heap limit [max] at most: the default of ZGC. */
    fun limit(live: Long, max: Long): Long = maxOf(MIN, live * 2).coerceAtMost(max / 10 * 9)

    /** Does nothing with another collector or an own heap limit. */
    fun start() {
        val collector = ManagementFactory.getGarbageCollectorMXBeans().find { it.name == COLLECTOR } ?: return
        val machine = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean::class.java) ?: return
        val options = listOf(SOFT, MAX).map { machine.getVMOption(it) }
        if (options.any { it.origin != VMOption.Origin.ERGONOMIC && it.origin != VMOption.Origin.DEFAULT }) return
        val max = options.last().value.toLong()

        fun update(live: Long) = machine.setVMOption(SOFT, limit(live, max).toString())
        update(0L)
        (collector as NotificationEmitter).addNotificationListener({ notification, _ ->
            if (notification.type != GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION) return@addNotificationListener
            val info = GarbageCollectionNotificationInfo.from(notification.userData as CompositeData)
            info.gcInfo.memoryUsageAfterGc[POOL]?.let { update(it.used) }
        }, null, null)
    }
}
