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
    var frames = SampleLog<Long>()
        private set
    var frameWindow = FrameWindow()
        private set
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

    /** Uses the client wide frame log of [samples], so frame samples survive this sample set's disconnect. */
    internal fun shareFrames(samples: DebugSamples) {
        frames = samples.frames
        frameWindow = samples.frameWindow
    }

    fun frameEnd(nanos: Long) {
        if (lastFrameEnd != 0L) (nanos - lastFrameEnd).let { frames += it; frameWindow += it }
        lastFrameEnd = nanos
    }

    fun connectionTick() {
        bandwidth += received.getAndSet(0)
        if (++connectionTicks % 20 != 0) return
        sentAverage = 0.25f * sentPackets.getAndSet(0) + 0.75f * sentAverage
        receivedAverage = 0.25f * receivedPackets.getAndSet(0) + 0.75f * receivedAverage
    }

    /** Sends a ping timestamp and records the round trip of its echo, both in monotonic milliseconds. */
    fun pong(payload: Long, now: Long = millis()) {
        ping += now - payload
    }

    /** The average work of the last [TICK_TIME_WINDOW] server ticks in ms, their idle time left out. */
    fun tickTime(): Float? {
        val samples = ticks.toList().takeLast(TICK_TIME_WINDOW).ifEmpty { return null }
        return (samples.sumOf { it.getOrElse(0) { 0L } - it.getOrElse(3) { 0L } } / 1_000_000.0 / samples.size).toFloat()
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

    /** Frame times since the last [drain], kept as a 0.1 ms histogram so recording does not allocate. */
    class FrameWindow {
        private val buckets = IntArray(BUCKETS)
        private var count = 0
        private var worst = 0L

        @Synchronized
        operator fun plusAssign(nanos: Long) {
            buckets[(nanos / BUCKET_NANOS).coerceIn(0, BUCKETS - 1L).toInt()]++
            count++
            if (nanos > worst) worst = nanos
        }

        /** The median and worst frame time in milliseconds and the frame count, then starts a new window. */
        @Synchronized
        fun drain(): Triple<Float, Float, Int> {
            var seen = 0
            var median = 0
            while (median < BUCKETS - 1 && seen + buckets[median] <= count / 2) seen += buckets[median++]
            val result = Triple(if (count == 0) 0.0f else (median + 0.5f) * BUCKET_NANOS / 1_000_000.0f, worst / 1_000_000.0f, count)
            buckets.fill(0)
            count = 0
            worst = 0L
            return result
        }

        private companion object {
            const val BUCKET_NANOS = 100_000L
            const val BUCKETS = 10_000
        }
    }

    companion object {
        const val SIZE = 240
        const val TICK_TIME = 0
        const val TICK_TIME_LENGTH = 4
        const val TICK_TIME_WINDOW = 100

        fun millis() = System.nanoTime() / 1_000_000L
    }
}
