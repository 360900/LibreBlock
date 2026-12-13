/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.debug

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Sample logs of the debug charts (spec ui/hud statement 79e). */
class DebugSamples {
    val frames = SampleLog<Long>()
    val ticks = SampleLog<LongArray>()
    val ping = SampleLog<Long>()
    val bandwidth = SampleLog<Long>()
    val received = AtomicLong()
    val sentPackets = AtomicInteger()
    val receivedPackets = AtomicInteger()
    var sentAverage = 0.0f
        private set
    var receivedAverage = 0.0f
        private set
    private var connectionTicks = 0
    private var lastFrameEnd = 0L

    fun frameEnd(nanos: Long) {
        if (lastFrameEnd != 0L) frames += nanos - lastFrameEnd
        lastFrameEnd = nanos
    }

    fun connectionTick() {
        bandwidth += received.getAndSet(0)
        if (++connectionTicks % 20 != 0) return
        sentAverage = 0.25f * sentPackets.getAndSet(0) + 0.75f * sentAverage
        receivedAverage = 0.25f * receivedPackets.getAndSet(0) + 0.75f * receivedAverage
    }

    fun disconnect() {
        ticks.clear()
        ping.clear()
        bandwidth.clear()
        received.set(0)
    }

    class SampleLog<T> {
        private val samples = ArrayDeque<T>()

        @Synchronized
        operator fun plusAssign(sample: T) {
            samples += sample
            if (samples.size > SIZE) samples.removeFirst()
        }

        @Synchronized
        fun clear() = samples.clear()

        @Synchronized
        fun toList(): List<T> = samples.toList()

        val size @Synchronized get() = samples.size
    }

    companion object {
        const val SIZE = 240
        const val TICK_TIME = 0
        const val TICK_TIME_LENGTH = 4
    }
}
