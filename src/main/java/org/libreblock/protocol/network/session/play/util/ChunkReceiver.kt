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

package org.libreblock.protocol.network.session.play.util

import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.NextChunkBatchC2SP

/** Estimates ns/chunk from chunk_batch_start/finished arrival times and sends chunk_batch_received. */
class ChunkReceiver(
    private val session: PlaySession,
    private val clock: () -> Long = System::nanoTime,
) {
    var averageNanosPerChunk: Double = INITIAL_NANOS_PER_CHUNK
        private set
    var weight: Int = 1
        private set
    private var startNanos: Long = clock()

    @Synchronized
    fun onBatchStart() {
        startNanos = clock()
    }

    @Synchronized
    fun onBatchDone(size: Int) {
        if (size > 0) {
            val sample = ((clock() - startNanos).toDouble() / size).coerceIn(averageNanosPerChunk / 3.0, averageNanosPerChunk * 3.0)
            averageNanosPerChunk = (averageNanosPerChunk * weight + sample) / (weight + 1)
            weight = minOf(MAX_WEIGHT, weight + 1)
        }
        val desired = (REPLY_NUMERATOR / averageNanosPerChunk).toFloat()
        session.connection.send(NextChunkBatchC2SP(desired))
    }

    @Synchronized
    fun reset() {
        averageNanosPerChunk = INITIAL_NANOS_PER_CHUNK
        weight = 1
        startNanos = clock()
    }

    companion object {
        const val INITIAL_NANOS_PER_CHUNK = 2_000_000.0
        const val MAX_WEIGHT = 49
        const val REPLY_NUMERATOR = 7_000_000.0
    }
}
