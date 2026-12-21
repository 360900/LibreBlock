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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.manager.ChunkManager
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.local.LocalChunkManager
import org.libreblock.local.generator.ChunkBuilder
import org.libreblock.local.generator.ChunkGenerator
import org.libreblock.local.generator.VoidGenerator
import org.libreblock.local.storage.MemoryStorage
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.annotations.Test

/** The F3 "Client Chunks" line of other/gaps-11 Part 4. */
@Test(groups = ["client-chunks"])
class ClientChunksDebugTest {
    private val small = DimensionProperties(minY = 0, height = 16)

    private fun chunks(distance: Int): ChunkManager = ChunkFormatTestUtil.session(small).world.chunks.apply { setRadius(distance) }

    private fun ChunkManager.fill(range: IntRange) {
        for (x in range) for (z in range) update(ChunkPosition(x, z), ChunkData(), false)
    }

    private fun ChunkManager.line() = DebugHUDElement.clientChunks(this)

    fun `max follows the server view distance`() {
        assertEquals(chunks(10).line(), "0 loaded (729 max)")
        for (d in 0..2) assertEquals(chunks(d).line(), "0 loaded (121 max)")
        assertEquals(chunks(32).line(), "0 loaded (5041 max)")
        assertEquals(chunks(12).line(), "0 loaded (961 max)")
        assertEquals(chunks(8).line(), "0 loaded (529 max)")
    }

    fun `radius packet sets max`() {
        val session = ChunkFormatTestUtil.session(small)
        ViewDistanceS2CP(ChunkFormatTestUtil.buffer(session, ChunkFormatTestUtil.varInt(12))).handle(session)
        assertEquals(session.world.chunks.line(), "0 loaded (961 max)")
    }

    fun `stale chunks stay counted until their slot is taken`() {
        val chunks = chunks(10)
        chunks.fill(-10..10)
        assertEquals(chunks.line(), "441 loaded (729 max)")
        chunks.setCenter(ChunkPosition(100, 0))
        for (x in -10..10) for (z in -10..10) chunks -= ChunkPosition(x, z)
        assertEquals(chunks.line(), "441 loaded (729 max)")
        chunks.update(ChunkPosition(100, 0), ChunkData(), false)
        assertEquals(chunks.line(), "441 loaded (729 max)")
        assertEquals(chunks.stored(ChunkPosition(-8, 0)), null)
        chunks.update(ChunkPosition(100, 13), ChunkData(), false)
        assertEquals(chunks.line(), "442 loaded (729 max)")
    }

    fun `forgets inside the window lower the count`() {
        val chunks = chunks(10)
        chunks.fill(-10..10)
        for (x in 0 until 5) chunks -= ChunkPosition(x, 0)
        assertEquals(chunks.line(), "436 loaded (729 max)")
        chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        chunks.update(ChunkPosition(0, 0), ChunkData(), true)
        assertEquals(chunks.line(), "437 loaded (729 max)")
    }

    fun `radius change keeps the chunks of the new window`() {
        val smaller = chunks(10).apply { fill(-10..10) }
        smaller.setRadius(8)
        assertEquals(smaller.line(), "441 loaded (529 max)")
        val small = chunks(10).apply { fill(-10..10) }
        small.setRadius(2)
        assertEquals(small.line(), "121 loaded (121 max)")
    }

    fun `radius packet that keeps r rebuilds nothing`() {
        val same = chunks(0).apply { fill(-5..5) }
        same.setCenter(ChunkPosition(2, 0))
        same.setRadius(2)
        assertEquals(same.line(), "121 loaded (121 max)")

        val larger = chunks(0).apply { fill(-5..5) }
        larger.setCenter(ChunkPosition(2, 0))
        larger.setRadius(3)
        assertEquals(larger.line(), "110 loaded (169 max)")
    }

    fun `new world starts at 0`() {
        val chunks = chunks(10).apply { fill(-2..2) }
        chunks.clear()
        assertEquals(chunks.line(), "0 loaded (729 max)")
    }

    fun `local world keeps its chunks within the storage window`() {
        val session = ChunkFormatTestUtil.session(small)
        val d = session.profiles.block.viewDistance
        val loaded = (2 * d + 1) * (2 * d + 1)
        val width = 2 * (maxOf(2, d) + 3) + 1
        val manager = LocalChunkManager(session, MemoryStorage(session), VoidGenerator)
        manager.forceUpdate(ChunkPosition(0, 0))
        assertEquals(session.world.chunks.line(), "$loaded loaded (${width * width} max)")
        manager.forceUpdate(ChunkPosition(40, 0))
        assertEquals(session.world.chunks.line(), "$loaded loaded (${width * width} max)")
        assertEquals(session.world.chunks[ChunkPosition(40 + d, d)]?.position, ChunkPosition(40 + d, d))
    }

    fun `a move during the startup refresh keeps the destination chunks`() {
        val session = ChunkFormatTestUtil.session(small)
        val d = session.profiles.block.viewDistance
        val width = 2 * (maxOf(2, d) + 3) + 1
        val destination = ChunkPosition(40, 0)
        lateinit var manager: LocalChunkManager
        val move = Thread { manager.forceUpdate(destination) }
        manager = LocalChunkManager(session, MemoryStorage(session), object : ChunkGenerator {
            override fun generate(builder: ChunkBuilder) {
                if (move.state != Thread.State.NEW) return
                move.start()
                move.join(500)
            }
        })
        manager.forceUpdate(ChunkPosition(0, 0))
        move.join(10_000)
        assertFalse(move.isAlive)

        assertEquals(session.world.chunks.center, destination)
        assertEquals(session.world.chunks.line(), "${(2 * d + 1) * (2 * d + 1)} loaded (${width * width} max)")
        for (x in -d..d) for (z in -d..d) {
            val position = ChunkPosition(destination.x + x, destination.z + z)
            assertEquals(session.world.chunks[position]?.position, position)
        }
    }
}
