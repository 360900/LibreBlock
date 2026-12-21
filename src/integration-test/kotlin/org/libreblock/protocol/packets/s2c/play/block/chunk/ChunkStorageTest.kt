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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.BlockEntityData
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.chunk.ChunkSectionData
import org.libreblock.data.world.chunk.update.WorldUpdateTestUtil.collectUpdates
import org.libreblock.data.world.chunk.update.chunk.NeighbourSetUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.int
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicBoolean

@Test(groups = ["chunk-format"])
class ChunkStorageTest {
    private val small = DimensionProperties(minY = 0, height = 16)

    private fun body(x: Int, z: Int) = concat(int(x), int(z), ByteArray(1), bytes("08"), ByteArray(15))

    private fun send(session: PlaySession, x: Int, z: Int) {
        ChunkS2CP(ChunkFormatTestUtil.buffer(session, body(x, z))).handle(session)
    }

    fun `storage radius is the server view distance plus three`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.setRadius(2)
        assertEquals(session.world.chunks.radius, 5)
        session.world.chunks.setRadius(10)
        assertEquals(session.world.chunks.radius, 13)
    }

    fun `chunk outside the window is ignored`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.setRadius(2)
        send(session, 6, 0)

        assertNull(session.world.chunks[ChunkPosition(6, 0)])
        assertEquals(session.world.chunks.isInWindow(ChunkPosition(6, 0)), false)
    }

    fun `chunk inside a large window is accepted`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.setRadius(10)
        send(session, 13, -13)

        assertNotNull(session.world.chunks[ChunkPosition(13, -13)])
    }

    fun `center change only moves the window`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunks = session.world.chunks
        chunks.setRadius(2)
        val chunk = chunks.update(ChunkPosition(3, 0), ChunkData(), false)

        chunks.setCenter(ChunkPosition(20, 0))
        assertNull(chunks[ChunkPosition(3, 0)])

        chunks.setCenter(ChunkPosition(0, 0))
        assertSame(chunks[ChunkPosition(3, 0)], chunk)
    }

    fun `a new chunk in a slot unloads its occupant at once`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunks = session.world.chunks
        chunks.setRadius(2)
        val position = ChunkPosition(3, 0)
        val old = chunks.update(position, chestData(session), false)
        old.light.enabled = true

        chunks.setCenter(ChunkPosition(10, 0))
        send(session, 14, 0)

        assertNull(chunks.stored(position))
        assertEquals(old.light.enabled, false)
        assertNull(old.getBlockEntity(InChunkPosition(1, 0, 1)))
        assertNotNull(chunks[ChunkPosition(14, 0)])
    }

    fun `radius change drops chunks without an unload step`() {
        val session = createSession(dimension = small)
        val chunks = session.world.chunks
        chunks.setRadius(10) // r = 13
        val position = ChunkPosition(12, 0)
        val chunk = chunks.update(position, chestData(session), false)
        chunk.light.enabled = true
        val pig = Pig(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(12 * 16 + 0.5, 64.0, 0.5), EntityRotation.EMPTY).apply { init() }
        session.world.entities.add(1, null, pig)
        assertTrue(pig.isTicking)

        chunks.setRadius(5) // r = 8
        assertNull(chunks[position])
        assertSame(chunks.stored(position), chunk)
        assertEquals(chunk.light.enabled, true)
        assertTrue(pig.isTicking)

        chunks.unload(position) // no longer in storage, does nothing
        assertSame(chunks.stored(position), chunk)
        assertTrue(pig.isTicking)

        chunks.setRadius(10) // r = 13 again
        assertNull(chunks[position])
    }

    fun `forget without a stored chunk keeps its entities ticking`() {
        val session = createSession(dimension = small)
        val chunks = session.world.chunks
        chunks.setRadius(2)
        val position = ChunkPosition(3, 0)
        val pig = Pig(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(3 * 16 + 0.5, 64.0, 0.5), EntityRotation.EMPTY).apply { init() }
        session.world.entities.add(1, null, pig)
        chunks.enableTicking(position) // as a chunk biomes entry does

        chunks.unload(position)
        assertTrue(pig.isTicking)

        chunks.update(position, ChunkData(), false)
        chunks.unload(position)
        assertFalse(pig.isTicking)
    }

    fun `chunk resent after a radius change replaces the dropped column without unloading it`() {
        val session = createSession(dimension = small)
        val chunks = session.world.chunks
        chunks.setRadius(10)
        val position = ChunkPosition(12, 0)
        val old = chunks.update(position, chestData(session), false)
        old.light.enabled = true
        chunks.setRadius(5)
        chunks.setRadius(10)
        assertNull(chunks[position])

        val replacement = chunks.update(position, ChunkData(), false)

        assertSame(chunks[position], replacement)
        assertSame(chunks.stored(position), replacement)
        assertNotSame(old, replacement)
        assertEquals(old.light.enabled, true)
        assertNotNull(old.getBlockEntity(InChunkPosition(1, 0, 1)))
    }

    fun `chunk resent after a radius change notifies neighbours and moves entities to the replacement`() {
        val session = createSession(dimension = small)
        val chunks = session.world.chunks
        chunks.setRadius(10)
        val position = ChunkPosition(12, 0)
        val neighbourPosition = ChunkPosition(13, 0)
        val old = chunks.update(position, chestData(session), false)
        val neighbour = chunks.update(neighbourPosition, ChunkData(), false)
        chunks.setRadius(5)
        chunks.setRadius(10)
        chunks.takeLoadingRecord()

        val pig = Pig(session, session.registries.entityType[Pig]!!, EntityData(session), Vec3d(12 * 16 + 0.5, 64.0, 0.5), EntityRotation.EMPTY).apply { init() }
        session.world.entities.add(1, null, pig)
        assertSame(pig.physics.positionInfo.chunk, old)
        val events = session.world.collectUpdates()

        val replacement = chunks.update(position, ChunkData(), false)

        val record = chunks.takeLoadingRecord()
        assertEquals(record.columnsAdded, setOf(position))
        assertTrue(record.columnsRemoved.isEmpty())
        assertTrue(events.any { it is NeighbourSetUpdate && it.chunk === neighbour })
        assertSame(pig.physics.positionInfo.chunk, replacement)
        assertTrue(pig.isTicking)
    }

    /** Lookups run on other threads (light engine, mesher) while a radius packet replaces the storage: radius and slots change together. */
    fun `lookups stay valid while the radius changes`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunks = session.world.chunks
        chunks.setRadius(2)
        val position = ChunkPosition(3, 0)
        val chunk = chunks.update(position, ChunkData(), false)
        val stop = AtomicBoolean()
        var error: Throwable? = null
        val reader = Thread {
            try {
                while (!stop.get()) {
                    for (offset in -40..40) chunks[ChunkPosition(offset, offset)]
                    assertSame(chunks[position], chunk)
                }
            } catch (thrown: Throwable) {
                error = thrown
            }
        }
        reader.start()
        repeat(20000) { chunks.setRadius(if (it % 2 == 0) 30 else 2) }
        stop.set(true)
        reader.join()
        error?.let { throw it }
    }

    fun `radius does not grow below three`() {
        val session = ChunkFormatTestUtil.session(small)
        session.world.chunks.setRadius(2)
        session.world.chunks.setRadius(1)
        assertEquals(session.world.chunks.radius, 5)
    }

    fun `new world resets chunks and center but keeps the radius`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunks = session.world.chunks
        chunks.setRadius(2)
        chunks.update(ChunkPosition(3, 0), ChunkData(), false)
        chunks.setCenter(ChunkPosition(4, 4))

        session.world.clear()

        assertEquals(chunks.chunks.size, 0)
        assertEquals(chunks.center, ChunkPosition.EMPTY)
        assertEquals(chunks.radius, 5)
    }

    fun `forget outside the window keeps the chunk but still runs its light task`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunks = session.world.chunks
        chunks.setRadius(2)
        val position = ChunkPosition(3, 0)
        val chunk = chunks.update(position, ChunkData(), false)
        chunk.light.enabled = true
        chunks.setCenter(ChunkPosition(20, 0))

        UnloadChunkS2CP(ChunkFormatTestUtil.buffer(session, long(position.raw))).handle(session)
        session.world.lightTasks.frame()

        assertSame(chunks.stored(position), chunk)
        assertEquals(chunk.light.enabled, false)
    }

    fun `forget of a loaded chunk removes it at once`() {
        val session = ChunkFormatTestUtil.session(small)
        val chunks = session.world.chunks
        chunks.setRadius(2)
        val position = ChunkPosition(3, 0)
        val chunk = chunks.update(position, ChunkData(), false)
        chunk.light.enabled = true

        UnloadChunkS2CP(ChunkFormatTestUtil.buffer(session, long(position.raw))).handle(session)
        session.world.lightTasks.frame()

        assertNull(chunks.stored(position))
        assertEquals(chunk.light.enabled, false)
    }

    fun `clearing a chunk section stops its block entities`() {
        val session = createSession(worldSize = 1)
        val position = BlockPosition(1, 64, 1)
        val jukebox = IT.REGISTRIES.block[minecraft("jukebox")]!!.states.default
        session.world[position] = jukebox
        val record = SoundInstance.record(minecraft("music_disc.cat"), position)
        session.world.records[position] = record
        session.world.chunks.update(position.chunkPosition, ChunkData(sections = Array(session.world.dimension.sections) { ChunkSectionData(0, 0, null, null) }), false)
        assertNull(session.world.records[position])
        session.world[position] = jukebox
        session.world.records[position] = record
        session.world.chunks.unload(position.chunkPosition)
        assertNull(session.world.records[position])
    }

    private fun chestData(session: PlaySession): ChunkData {
        val blocks = arrayOfNulls<Array<BlockState?>?>(session.world.dimension.sections)
        val chest = session.registries.blockState.forceGet(ChunkFormatTestUtil.blockId(session, "chest"))!!
        blocks[0] = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).also {
            it[InSectionPosition(1, 0, 1).index] = chest
        }
        return ChunkData(
            blocks = blocks,
            blockEntities = listOf(BlockEntityData(InChunkPosition(1, 0, 1), ChunkFormatTestUtil.blockEntityType(session, "chest"), emptyMap())),
        )
    }
}
