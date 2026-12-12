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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.util.ChunkReceiver
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.NextChunkBatchC2SP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.block.chunk.batch.ChunkBatchDoneS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.batch.ChunkBatchStartS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksBatchRateTest {

    private class Clock(var now: Long = 0L) : () -> Long {
        override fun invoke(): Long = now
    }

    private fun setup(clock: Clock): Pair<PlaySession, TestNetwork> {
        val session = ChunkFormatTestUtil.session()
        val util = SessionUtil::class.java.allocate()
        util::chunkReceiver.forceSet(ChunkReceiver(session, clock))
        session::util.forceSet(util)
        return session to (session.connection as TestNetwork)
    }

    private fun takeWireReply(session: PlaySession, network: TestNetwork): ByteArray {
        val packet = network.take() as NextChunkBatchC2SP
        val out = PlayOutByteBuffer(session)
        out.writeByte(0x0B)
        packet.write(out)
        return out.toArray()
    }

    fun `new session finish k 0 sends 3_5`() {
        val clock = Clock(1_000_000L)
        val (session, network) = setup(clock)

        val packet = bytes("0C 00")
        assertEquals(packet[0].toInt() and 0xFF, 12)
        ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, packet.copyOfRange(1, packet.size))).handle(session)

        assertEquals(takeWireReply(session, network), bytes("0B 40 60 00 00"))
        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 2_000_000.0)
        assertEquals(session.util.chunkReceiver.weight, 1)
    }

    fun `start then finish k 10 after 10 ms updates average and sends 4_6666665`() {
        val clock = Clock(0L)
        val (session, network) = setup(clock)

        ChunkBatchStartS2CP(ChunkFormatTestUtil.buffer(session, ByteArray(0))).handle(session)
        clock.now = 10_000_000L
        ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, varInt(10))).handle(session)

        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 1_500_000.0)
        assertEquals(session.util.chunkReceiver.weight, 2)
        assertEquals(takeWireReply(session, network), bytes("0B 40 95 55 55"))

        // Second batch: a=1500000, w=2, start, finish k=5 after 100 ms -> q clamped to 4500000, a=2500000, w=3 -> 2.8
        ChunkBatchStartS2CP(ChunkFormatTestUtil.buffer(session, ByteArray(0))).handle(session)
        clock.now += 100_000_000L
        ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, varInt(5))).handle(session)

        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 2_500_000.0)
        assertEquals(session.util.chunkReceiver.weight, 3)
        assertEquals(takeWireReply(session, network), bytes("0B 40 33 33 33"))
    }

    fun `instant finish clamps sample to a div 3 and sends 5_25`() {
        val clock = Clock(5_000L)
        val (session, network) = setup(clock)

        ChunkBatchStartS2CP(ChunkFormatTestUtil.buffer(session, ByteArray(0))).handle(session)
        ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, varInt(64))).handle(session)

        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 4_000_000.0 / 3.0, 1e-6)
        assertEquals(session.util.chunkReceiver.weight, 2)
        assertEquals(takeWireReply(session, network), bytes("0B 40 A8 00 00"))
    }

    fun `weight caps at 49 and updates with weight 49 to 1`() {
        val clock = Clock(0L)
        val (session, network) = setup(clock)

        // Drive w from 1 to 49 keeping a = 2_000_000.0
        repeat(48) {
            ChunkBatchStartS2CP(ChunkFormatTestUtil.buffer(session, ByteArray(0))).handle(session)
            clock.now += 2_000_000L
            ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, varInt(1))).handle(session)
            network.take()
        }
        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 2_000_000.0, 1e-6)
        assertEquals(session.util.chunkReceiver.weight, 49)

        ChunkBatchStartS2CP(ChunkFormatTestUtil.buffer(session, ByteArray(0))).handle(session)
        clock.now += 1_000_000L
        ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, varInt(1))).handle(session)

        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 1_980_000.0, 1e-6)
        assertEquals(session.util.chunkReceiver.weight, 49)
        assertEquals(takeWireReply(session, network), bytes("0B 40 62 43 3B"))
    }

    fun `negative batch size leaves state unchanged and still sends reply`() {
        val clock = Clock(0L)
        val (session, network) = setup(clock)

        ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, varInt(-3))).handle(session)

        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 2_000_000.0)
        assertEquals(session.util.chunkReceiver.weight, 1)
        assertEquals(takeWireReply(session, network), bytes("0B 40 60 00 00"))
    }

    fun `finish without preceding start measures from session start`() {
        val clock = Clock(100_000L)
        val (session, network) = setup(clock)

        clock.now = 10_100_000L // 10 ms since session start
        ChunkBatchDoneS2CP(ChunkFormatTestUtil.buffer(session, varInt(10))).handle(session)

        assertEquals(session.util.chunkReceiver.averageNanosPerChunk, 1_500_000.0)
        assertEquals(session.util.chunkReceiver.weight, 2)
        assertEquals(takeWireReply(session, network), bytes("0B 40 95 55 55"))
    }
}
