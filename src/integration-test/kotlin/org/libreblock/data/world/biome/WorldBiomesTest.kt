/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.biome

import de.bixilon.kutil.exception.Broken
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.TestBiomes
import org.libreblock.data.world.World
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.biome.source.BiomeSource
import org.libreblock.data.world.biome.source.BiomeSourceFlags
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.biome.source.PalettedBiomeArray
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test(groups = ["biomes"])
class WorldBiomesTest {
    private val b1 = TestBiomes.TEST1
    private val b2 = TestBiomes.TEST2
    private val b3 = TestBiomes.TEST3

    private fun create(source: (ChunkPosition) -> BiomeSource): World {
        val session = createSession(0)
        session.world.initialize(1, source)

        return session.world
    }

    fun `from world`() {
        val world = create { if (it.x == 0 && it.z == 0) PositionedSource(InChunkPosition(1, 2, 3), b1, b3) else DummyBiomeSource(b2) }
        assertEquals(world.biomes[BlockPosition(1, 2, 3)], b1)
        assertEquals(world.biomes[BlockPosition(1, 2, 4)], b3)
        assertEquals(world.biomes[BlockPosition(16, 2, 4)], b2)
        assertEquals(world.biomes[BlockPosition(1, 2, 3)], b1)
        assertEquals(world.biomes[BlockPosition(1, 2, 4)], b3)
        assertEquals(world.biomes[BlockPosition(16, 2, 4)], b2)
    }

    fun `from world with chunk `() {
        val world = create { if (it.x == 0 && it.z == 0) PositionedSource(InChunkPosition(1, 2, 3), b1, b3) else DummyBiomeSource(b2) }
        val chunk = world.chunks[0, 0]!!
        assertEquals(world.biomes.accessor[chunk, InChunkPosition(1, 2, 3)], b1)
        assertEquals(world.biomes.accessor[chunk, InChunkPosition(1, 2, 4)], b3)
    }

    fun `from world with negative coordinates`() {
        val world = create { if (it.x == -1 && it.z == -1) PositionedSource(InChunkPosition(15, 2, 14), b1, b3) else DummyBiomeSource(b2) }
        assertEquals(world.biomes[BlockPosition(-1, 2, -2)], b1)
        assertEquals(world.biomes[BlockPosition(-1, 2, -6)], b3)
        assertEquals(world.biomes[BlockPosition(1, 2, 6)], b2)
        assertEquals(world.biomes[BlockPosition(-1, 2, -2)], b1)
    }

    fun `biomes are read from the container on every lookup`() {
        val source = CounterSource(b1)
        val world = create { source }
        world.chunks[0, 0]!!.sections.create(0)

        assertEquals(source.counter, 0)
        assertEquals(world.biomes[BlockPosition(1, 2, 3)], b1)
        assertEquals(source.counter, 1)
        assertEquals(world.biomes[BlockPosition(1, 2, 3)], b1)
        assertEquals(source.counter, 2)
    }


    private fun tall(chunk: ChunkPosition, section: Int, index: Int): World {
        val session = createSession(0, dimension = DimensionProperties(minY = -64, height = 384))
        session.world.initialize(2) { position ->
            val containers = arrayOfNulls<Array<Biome?>?>(24)
            if (position == chunk) containers[section] = arrayOfNulls<Biome?>(ChunkSize.BLOCKS_PER_SECTION).also { it[index] = b1 }
            PalettedBiomeArray(containers, -4, 4)
        }
        return session.world
    }

    fun `lookup below the world clamps to the bottom layer`() {
        val world = tall(ChunkPosition(-1, 1), 0, 15)
        assertEquals(world.biomes[BlockPosition(-1, -100, 16)], b1)
        assertEquals(world.biomes[BlockPosition(-1, -64, 16)], b1)
        assertNull(world.biomes[BlockPosition(-2, -64, 16)])
    }

    fun `lookup above the world clamps to the top layer`() {
        val world = tall(ChunkPosition(2, -2), 23, 4080)
        assertEquals(world.biomes[BlockPosition(32, 400, -17)], b1)
        assertEquals(world.biomes[BlockPosition(32, 319, -17)], b1)
        assertNull(world.biomes[BlockPosition(32, 318, -17)])
    }

    fun `chunk lookup clamps y to the world`() {
        val world = tall(ChunkPosition(2, -2), 23, 4080)
        val chunk = world.chunks[2, -2]!!
        assertEquals(world.biomes.accessor[chunk, InChunkPosition(0, 400, 15)], b1)
        val bottom = tall(ChunkPosition(-1, 1), 0, 15)
        assertEquals(bottom.biomes.accessor[bottom.chunks[-1, 1]!!, InChunkPosition(15, -100, 0)], b1)
    }

    fun `unloaded chunk is plains`() {
        val world = tall(ChunkPosition(0, 0), 0, 0)
        val plains = Biome(minecraft("plains"), temperature = 0.8f, downfall = 0.4f)
        world.session.registries.biome.add(0, plains)
        assertEquals(world.biomes[BlockPosition(100, 64, 100)], plains)
    }

    private class PositionedSource(
        val position: InChunkPosition,
        val biome: Biome?,
        val fallback: Biome?,
    ) : BiomeSource {
        override val flags get() = Broken()

        override fun get(position: InChunkPosition): Biome? {
            if (this.position != position) return fallback
            return biome
        }
    }

    private class CounterSource(var biome: Biome?) : BiomeSource {
        override val flags get() = Broken()
        var counter = 0

        override fun get(position: InChunkPosition): Biome? {
            counter++
            return biome
        }
    }
}
