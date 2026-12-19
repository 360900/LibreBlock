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

package org.libreblock.data.world

import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.audio.MusicManager
import org.libreblock.data.world.biome.WorldBiomes
import org.libreblock.data.world.biome.source.BiomeSource
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.border.WorldBorder
import org.libreblock.data.world.breaking.BlockBreakingProgress
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.light.LightTaskQueue
import org.libreblock.data.world.chunk.light.engine.LightEngine
import org.libreblock.data.world.chunk.manager.ChunkManager
import org.libreblock.data.world.container.SectionDataProvider
import org.libreblock.data.world.container.palette.PalettedArray
import org.libreblock.data.world.container.palette.SectionStorage
import org.libreblock.data.world.entities.WorldEntities
import org.libreblock.data.world.environment.WorldEnvironment
import org.libreblock.data.world.particle.ExplosionParticles
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.time.TickRateManager
import org.libreblock.data.world.time.WorldTime
import org.libreblock.data.world.view.TEST_WORLD_VIEW
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.util.VecUtil.sectionHeight
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.ITUtil.allocate

object WorldTestUtil {


    fun createWorld(session: PlaySession?, light: Boolean = false, capacity: Int = 0, dimension: DimensionProperties? = null): World {
        val world = World::class.java.allocate()
        world::lock.forceSet(RWLock.rwlock())
        world::chunks.forceSet(ChunkManager(world, maxOf(0, capacity)))
        world::light.forceSet(LightEngine(world))
        world::lightTasks.forceSet(LightTaskQueue(world))
        world::border.forceSet(WorldBorder())
        world::breaking.forceSet(BlockBreakingProgress())
        world::explosions.forceSet(ExplosionParticles())
        world::dimension.forceSet(DataObserver((dimension ?: DimensionProperties()).copy(light = light, skyLight = light)))
        world::session.forceSet(session)
        world::entities.forceSet(WorldEntities())
        world::view.forceSet(TEST_WORLD_VIEW)
        world::time.forceSet(DataObserver(WorldTime()))
        world::ticks.forceSet(TickRateManager())
        world::biomes.forceSet(WorldBiomes(world))
        world::weather.forceSet(DataObserver(WorldWeather.SUNNY))
        world::random.forceSet(java.util.Random())
        world::soundSeeds.forceSet(java.util.Random())
        world::records.forceSet(mutableMapOf())
        world::hardcore.forceSet(DataObserver(false))
        world::difficulty.forceSet(DataObserver(null))
        world::name.forceSet(DataObserver(null))
        world::seaLevel.forceSet(63)
        world::environment.forceSet(WorldEnvironment(world))
        if (session != null) world::music.forceSet(MusicManager(session))
        world::neighborShapeUpdater.forceSet(null)

        return world
    }

    fun World.initialize(size: Int, biome: (ChunkPosition) -> BiomeSource = { DummyBiomeSource(null) }) {
        for (x in -size..size) {
            for (z in -size..size) {
                val position = ChunkPosition(x, z)
                chunks[position] = ChunkData(biomeSource = biome.invoke(position))
                if (dimension.light) light.setLit(position, true)
            }
        }
    }

    /** What the client does for blocks it sets itself: light status of the sections, sky source heights and light checks (spec `light/engine` 3.1, 7.1). */
    private fun World.updateLight(start: BlockPosition, end: BlockPosition) {
        for (cx in (start.x shr 4)..(end.x shr 4)) for (cz in (start.z shr 4)..(end.z shr 4)) {
            val chunk = chunks[ChunkPosition(cx, cz)] ?: continue
            chunk.light.sources.recalculate()
            for (height in (start.y shr 4)..(end.y shr 4)) light.setEmpty(cx, height, cz, chunk[height]?.blocks?.isEmpty != false)
        }
        for (x in start.x..end.x) for (y in start.y..end.y) for (z in start.z..end.z) {
            if (chunks[ChunkPosition(x shr 4, z shr 4)] != null) light.check(x, y, z)
        }
    }

    fun World.fill(startX: Int, startY: Int, startZ: Int, endX: Int, endY: Int, endZ: Int, state: BlockState?, superUnsafe: Boolean = true) {
        fill(BlockPosition(startX, startY, startZ), BlockPosition(endX, endY, endZ), state, superUnsafe)
    }

    fun World.fill(start: BlockPosition, end: BlockPosition, state: BlockState?, superUnsafe: Boolean = true) {
        // TODO: this can be optimized more (loop chunk after chunk, not x->z)
        var chunk: Chunk? = null
        for (z in start.z..end.z) {
            for (x in start.x..end.x) {
                val chunkPosition = ChunkPosition(x shr 4, z shr 4)
                if (chunk == null) {
                    chunk = this.chunks[chunkPosition] ?: continue
                } else if (chunk.position != chunkPosition) {
                    chunk = chunk.neighbours.traceChunk(chunkPosition - chunk.position) ?: continue
                }
                for (y in start.y..end.y) {
                    val position = BlockPosition(x, y, z)
                    val section = chunk.getOrPut(y.sectionHeight) ?: continue
                    if (superUnsafe) {
                        val data = DATA[section.blocks] as SectionStorage<BlockState>? ?: PalettedArray.empty(ChunkSize.BLOCKS_PER_SECTION)
                        DATA[section.blocks] = data.with(position.inSectionPosition.index, state)
                    } else {
                        section.blocks.unsafeSet(position.inSectionPosition, state)
                    }
                }
            }
        }

        if (superUnsafe) {
            for (x in (start.x shr 4)..(end.x shr 4)) {
                for (z in (start.z shr 4)..(end.z shr 4)) {
                    val chunkPosition = ChunkPosition(x, z)
                    chunk = if (chunk != null) {
                        chunk.neighbours.traceChunk(chunkPosition - chunk.position) ?: continue
                    } else {
                        this.chunks[chunkPosition] ?: continue
                    }
                    for (sectionHeight in (start.y shr 4)..(end.y shr 4)) {
                        val section = chunk[sectionHeight] ?: continue
                        section.blocks.recalculate()
                    }
                }
            }
        }
        if (dimension.light) updateLight(start, end)
    }

    private val DATA = SectionDataProvider::class.java.getFieldOrNull("data")!!
}
