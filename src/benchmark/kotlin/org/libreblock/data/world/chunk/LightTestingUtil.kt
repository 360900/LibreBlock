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

package org.libreblock.data.world.chunk

import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantRWLock
import de.bixilon.kutil.enums.inline.IntInlineSet
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.blocks.light.LightProperties
import org.libreblock.data.registries.blocks.light.OpaqueProperty
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.manager.SingleStateManager
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.TestBlock
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.chunk.ChunkSectionManagement
import org.libreblock.data.world.chunk.light.engine.LightEngine
import org.libreblock.data.world.chunk.light.section.ChunkLight
import org.libreblock.data.world.chunk.manager.ChunkManager
import org.libreblock.data.world.chunk.neighbours.ChunkNeighbours
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.versions.Versions
import org.objenesis.ObjenesisStd
import org.testng.annotations.Test

const val SECTIONS = 16

object LightTestingUtil {
    private val world = createWorld()

    fun createSession(): PlaySession {
        val session = ObjenesisStd().newInstance(PlaySession::class.java)

        Session::events.field[session] = EventMaster()
        return session
    }

    fun createWorld(): World {
        val objenesis = ObjenesisStd()
        val world = objenesis.newInstance(World::class.java)
        world::dimension.forceSet(DataObserver(DimensionProperties(skyLight = true)))
        world::session.forceSet(createSession())
        world::lock.forceSet(RWLock.rwlock())
        world::chunks.forceSet(ChunkManager(world))
        world::light.forceSet(LightEngine(world))

        return world
    }

    fun createEmptyChunk(position: ChunkPosition): Chunk {
        val objenesis = ObjenesisStd()
        val chunk = objenesis.newInstance(Chunk::class.java)

        chunk::lock.forceSet(ReentrantRWLock())
        chunk::position.forceSet(position.raw)
        chunk::world.forceSet(world)
        chunk::light.forceSet(ChunkLight(chunk))
        chunk::neighbours.forceSet(ChunkNeighbours(chunk))
        chunk::sections.forceSet(ChunkSectionManagement(chunk))
        world.chunks.chunks.unsafe[position] = chunk
        world.light.setLit(position, true)

        return chunk
    }

    fun createChunkWithNeighbours(): Chunk {
        val chunk = createEmptyChunk(ChunkPosition.EMPTY)
        for (x in -1..1) {
            for (z in -1..1) {
                val offset = ChunkPosition(x, z)
                if (offset == ChunkPosition.EMPTY) {
                    continue
                }
                chunk.neighbours[offset] = createEmptyChunk(offset)
            }
        }

        return chunk
    }

    fun ChunkSection.fill(state: BlockState) {
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            blocks.unsafeSet(InSectionPosition(index), state)
        }
    }

    fun Chunk.fillBottom(state: BlockState) {
        getOrPut(0)!!.fill(state)
    }

    @Test
    fun testChunkTestingUtil() {
        createChunkWithNeighbours()
    }

    fun createBlock(name: String, luminance: Int, lightProperties: LightProperties): Block {
        val block = TestBlock(libreblock(name), BlockSettings(Versions.AUTOMATIC))
        val state = BlockState(block, properties = emptyMap(), luminance = luminance, lightProperties = lightProperties, flags = IntInlineSet() + BlockStateFlags.FULL_OPAQUE)

        block::states.forceSet(SingleStateManager(state))

        return block
    }

    fun createSolidBlock(): Block {
        return createBlock("solid", 0, OpaqueProperty)
    }

    fun createOpaqueLight(): Block {
        return createBlock("solid_light", 15, OpaqueProperty)
    }
}
