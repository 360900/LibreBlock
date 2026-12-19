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

import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlocksS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varLong
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.annotations.Test

@Test(groups = ["chunk-format"])
class BlockUpdateFormatTest {
    private val session by lazy { ChunkFormatTestUtil.session(DimensionProperties(minY = 0, height = 256)) }

    fun `block update with an unknown state is a decode error`() {
        val body = concat(long(0), varInt(37840))
        assertEquals(runCatching { BlockS2CP(ChunkFormatTestUtil.buffer(session, body)) }.exceptionOrNull() != null, true)
    }

    fun `section block update with an unknown state outside the world is ignored`() {
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val entry = (37840L shl 12) or 0
        val body = concat(long(20), varInt(1), varLong(entry))

        BlocksS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session)
    }

    fun `section block update with an unknown state inside the world is a lookup error`() {
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val entry = (37840L shl 12) or 0
        val body = concat(long(0), varInt(1), varLong(entry))
        val packet = BlocksS2CP(ChunkFormatTestUtil.buffer(session, body))

        assertEquals(runCatching { packet.handle(session) }.exceptionOrNull() != null, true)
        assertNotNull(chunk)
    }

    fun `section block update far above the world does not wrap into it`() {
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        chunk[InChunkPosition(0, 0, 0)] = null
        BlocksS2CP(ChunkFormatTestUtil.buffer(session, concat(long(256), varInt(1), varLong((1L shl 12) or 0)))).handle(session)
        BlocksS2CP(ChunkFormatTestUtil.buffer(session, concat(long(256), varInt(1), varLong((37840L shl 12) or 0)))).handle(session)

        assertEquals(chunk[InChunkPosition(0, 0, 0)], null)
    }

    fun `section block update applies a known state`() {
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val entry = (1L shl 12) or 0
        val body = concat(long(0), varInt(1), varLong(entry))

        BlocksS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session)

        assertEquals(chunk[InChunkPosition(0, 0, 0)]!!.block.identifier.path, "stone")
    }
}
