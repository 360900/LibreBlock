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

package org.libreblock.data.world.container

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.heightmap.ChunkHeightmaps
import org.libreblock.data.world.container.palette.ArraySectionStorage
import org.libreblock.data.world.container.palette.SectionStorage
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.chunk.sections.SectionSnapshot
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.management.ManagementFactory
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** How much of a section is read by work that runs for every tick, block change or meshed section. */
@Test(groups = ["chunk"])
class SectionWorkTest {
    private var reads = 0

    private inner class Counted<T>(val original: SectionStorage<T>) : SectionStorage<T> by original {
        override fun get(index: Int): T? {
            reads++
            return original[index]
        }

        override fun with(index: Int, value: T?): SectionStorage<T> = Counted(original.with(index, value))
    }

    private fun <T : Any> SectionDataProvider<T>.count() {
        val original = ArraySectionStorage(Array<Any?>(ChunkSize.BLOCKS_PER_SECTION) { this[InSectionPosition(it)] }.unsafeCast<Array<T?>>())
        setData(Counted(original))
        reads = 0
    }

    private fun session() = SessionTestUtil.createSession(worldSize = 1, light = true)
    private fun PlaySession.section(position: BlockPosition): ChunkSection = world.chunks[position.chunkPosition]!![position.sectionHeight]!!

    private class Ticked(session: PlaySession, position: BlockPosition, state: BlockState, val ticks: MutableList<BlockPosition>, val action: () -> Unit) : BlockEntity(session, position, state) {
        override fun tick() {
            ticks += position
            action()
        }
    }

    private fun PlaySession.place(position: BlockPosition, ticks: MutableList<BlockPosition>, action: () -> Unit = {}) {
        world[position] = TestBlockStates.ENTITY1
        section(position).entities[position.inSectionPosition] = Ticked(this, position, TestBlockStates.ENTITY1, ticks, action)
    }

    fun `a block entity tick reads only the entries in use`() {
        val session = session()
        val ticks = ArrayList<BlockPosition>()
        val low = BlockPosition(0, 64, 0)
        val high = BlockPosition(15, 79, 15)
        session.place(high, ticks)
        session.place(low, ticks)
        val entities = session.section(low).entities
        entities.count()
        session.world.chunks.tick()
        reads = 0
        repeat(10) { session.world.chunks.tick() }
        assertEquals(ticks, List(11) { listOf(high, low) }.flatten())
        assertTrue(reads <= 10 * 8, "reads: $reads")
    }

    fun `a block entity tick leaves out entries that an earlier one removed, and new ones start with the next tick`() {
        val session = session()
        val ticks = ArrayList<BlockPosition>()
        val first = BlockPosition(3, 65, 3)
        val removed = BlockPosition(4, 66, 3)
        val before = BlockPosition(3, 64, 3)
        val behind = BlockPosition(3, 70, 3)
        val last = BlockPosition(3, 72, 3)
        var placed = false
        session.apply {
            place(first, ticks) {
                if (placed) return@place
                placed = true
                section(removed).entities[removed.inSectionPosition] = null
                place(before, ticks)
                place(behind, ticks)
            }
            place(removed, ticks)
            place(last, ticks)
        }
        session.world.chunks.tick()
        assertEquals(ticks, listOf(first, last))
        ticks.clear()
        session.world.chunks.tick()
        assertEquals(ticks, listOf(first, last, before, behind))
    }

    fun `only chunks with block entities are ticked`() {
        val session = SessionTestUtil.createSession(worldSize = 2, light = true)
        assertEquals(session.world.chunks.ticker.due().size, 0)
        val ticks = ArrayList<BlockPosition>()
        val first = BlockPosition(1, 65, 2)
        val second = BlockPosition(-20, 80, 20)
        session.place(first, ticks)
        session.place(second, ticks)
        assertEquals(session.world.chunks.ticker.due().map { it.chunk.position }.toSet(), setOf(first.chunkPosition, second.chunkPosition))
        synchronized(session.world.chunks) { session.world.chunks.tick() } // inline
        assertEquals(ticks.toSet(), setOf(first, second))
        session.world[first] = null
        assertEquals(session.world.chunks.ticker.due().map { it.chunk.position }, listOf(second.chunkPosition))
    }

    fun `a tick does not walk the chunks, so it does not wait for a thread that changes them`() {
        val session = SessionTestUtil.createSession(worldSize = 2, light = true)
        val ticks = ArrayList<BlockPosition>()
        val position = BlockPosition(1, 65, 2)
        session.place(position, ticks)
        session.world.lock.lock()
        try {
            val tick = CompletableFuture.runAsync { session.world.chunks.tick() }
            tick.get(10, TimeUnit.SECONDS)
        } finally {
            session.world.lock.unlock()
        }
        assertEquals(ticks, listOf(position))
    }

    fun `block entities stop with their chunk and start with the one that replaces it`() {
        val session = SessionTestUtil.createSession(worldSize = 2, light = true)
        val chunks = session.world.chunks
        val ticks = ArrayList<BlockPosition>()
        val position = BlockPosition(1, 65, 2)
        val other = BlockPosition(20, 65, 2)
        session.place(position, ticks)
        session.place(other, ticks)
        chunks.unload(position.chunkPosition)
        assertEquals(chunks.ticker.due().map { it.chunk.position }, listOf(other.chunkPosition))
        chunks[position.chunkPosition] = ChunkData()
        chunks.tick()
        assertEquals(ticks, listOf(other))
        ticks.clear()
        session.place(position, ticks)
        chunks.tick()
        assertEquals(ticks, listOf(other, position))
        chunks.clear()
        assertEquals(chunks.ticker.due().size, 0)
    }

    fun `block entities placed and removed by other threads all tick`() {
        val session = SessionTestUtil.createSession(worldSize = 2, light = true)
        val chunks = session.world.chunks
        val positions = (0 until 8).map { BlockPosition((it % 4 - 2) * 16 + it, 64 + it * 16 % 64, (it / 4) * 16) }
        val done = AtomicBoolean()
        val ticker = CompletableFuture.runAsync { while (!done.get()) chunks.ticker.due() }
        val ticks = ArrayList<BlockPosition>()
        try {
            repeat(500) { round ->
                for (position in positions) {
                    if (round > 0) session.world[position] = null
                    session.place(position, ticks)
                }
                // the ticker thread takes a section out for a moment while it looks again, only a lost one stays away
                val end = System.nanoTime() + 1_000_000_000L
                var due = chunks.ticker.due().size
                while (due != positions.size && System.nanoTime() < end) due = chunks.ticker.due().size
                assertEquals(due, positions.size, "round $round")
            }
        } finally {
            done.set(true)
            ticker.join()
        }
    }

    fun `a section snapshot does not tick`() {
        val session = session()
        val position = BlockPosition(8, 72, 8)
        session.place(position, ArrayList())
        SectionSnapshot.of(session.world, position.sectionPosition)
        assertEquals(session.world.chunks.ticker.due().size, 1)
    }

    fun `block entities of all chunks tick in the order they were created`() {
        val session = SessionTestUtil.createSession(worldSize = 2, light = true)
        val ticks = ArrayList<BlockPosition>()
        val order = listOf(BlockPosition(20, 80, 20), BlockPosition(1, 90, 2), BlockPosition(-20, 80, 20), BlockPosition(1, 65, 2), BlockPosition(20, 65, 20))
        for (position in order) session.place(position, ticks)
        repeat(2) { session.world.chunks.tick() }
        assertEquals(ticks, order + order)
    }

    fun `a snapshot does not read the blocks one by one`() {
        val session = session()
        val position = BlockPosition(8, 72, 8)
        val ticks = ArrayList<BlockPosition>()
        session.world[position] = TestBlockStates.OPAQUE1
        session.world[position.plusX()] = TestBlockStates.TEST1
        session.place(BlockPosition(1, 65, 2), ticks)
        val section = session.section(position)
        section.blocks.count()
        section.entities.count()

        val copy = SectionSnapshot.of(session.world, position.sectionPosition).section!!
        assertEquals(reads, 0)
        assertEquals(copy.blocks.count, section.blocks.count)
        assertEquals(copy.blocks.minPosition, section.blocks.minPosition)
        assertEquals(copy.blocks.maxPosition, section.blocks.maxPosition)
        assertEquals(copy.blocks.fluidCount, section.blocks.fluidCount)
        assertEquals(copy.blocks.entityCount, section.blocks.entityCount)
        assertEquals(copy.blocks.luminantCount, section.blocks.luminantCount)
        assertEquals(copy.blocks.fullOpaqueCount, section.blocks.fullOpaqueCount)
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            val at = InSectionPosition(index)
            assertSame(copy.blocks[at], section.blocks[at])
            assertSame(copy.entities[at], section.entities[at])
            assertEquals(copy.blocks.fullOpaque[index], section.blocks.fullOpaque[index])
        }

        section.blocks[position.inSectionPosition] = null
        section.blocks[InSectionPosition(0, 0, 0)] = TestBlockStates.OPAQUE1
        assertSame(copy.blocks[position.inSectionPosition], TestBlockStates.OPAQUE1)
        assertTrue(copy.blocks.fullOpaque[position.inSectionPosition.index])
        assertNull(copy.blocks[InSectionPosition(0, 0, 0)])
        assertTrue(!copy.blocks.fullOpaque[0])
    }

    fun `reading a snapshot allocates nothing`() {
        val session = session()
        val position = BlockPosition(8, 72, 8)
        session.world[position] = TestBlockStates.OPAQUE1
        val snapshot = SectionSnapshot.of(session.world, position.sectionPosition)
        fun read(): Int {
            var found = 0
            for (x in -1..16) for (z in -1..16) if (snapshot.state(x, position.y, z) != null) found++
            return found
        }
        repeat(20) { read() }
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val thread = Thread.currentThread().threadId()
        val start = threads.getThreadAllocatedBytes(thread)
        repeat(10) { assertEquals(read(), 1) }
        val bytes = threads.getThreadAllocatedBytes(thread) - start
        assertTrue(bytes < 10 * 18 * 18 * 8, "$bytes bytes for ${10 * 18 * 18} reads")
    }

    fun `a block change looks the heightmap tags up once per map`() {
        val session = session()
        val bottom = BlockPosition(5, 1, 5)
        session.world[bottom] = TestBlockStates.OPAQUE1
        var lookups = 0
        val tag = Tag<RegistryItem>(setOf(TestBlockStates.OPAQUE1.block))
        val motion = mapOf(ChunkHeightmaps.TAG_MOTION to tag, ChunkHeightmaps.TAG_MOTION_NO_LEAVES to tag)
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(object : Map<ResourceLocation, Tag<RegistryItem>> by motion {
            override fun get(key: ResourceLocation): Tag<RegistryItem>? {
                lookups++
                return motion[key]
            }
        })))
        for (y in 2..60) session.world[BlockPosition(5, y, 5)] = TestBlockStates.TEST1
        val chunk = session.world.chunks[bottom.chunkPosition]!!
        lookups = 0
        chunk.heightmaps.onBlockChange(bottom.inChunkPosition)
        assertEquals(chunk.heightmaps[4]!![(5 shl 4) or 5], 1 - session.world.dimension.minY + 1)
        assertEquals(chunk.heightmaps[1]!![(5 shl 4) or 5], 60 - session.world.dimension.minY + 1)
        assertTrue(lookups <= 5, "lookups: $lookups")
    }
}
