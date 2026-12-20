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
import org.libreblock.data.entities.EntityEffects.inRain
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.BlockEntityData
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.chunk.ChunkSectionData
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.container.palette.PalettedArray
import org.libreblock.data.world.environment.Precipitation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.test.IT
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.world.chunk.heightmap.ChunkHeightmaps
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.BitSet

@Test(groups = ["chunk-format"])
class HeightmapFormatTest {
    private val session by lazy { ChunkFormatTestUtil.session() }
    private var next = 100

    private fun chunk(state: BlockState? = null): Chunk {
        val blocks = arrayOfNulls<Array<BlockState?>?>(session.world.dimension.sections)
        if (state != null) {
            blocks[4] = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).also {
                it[InSectionPosition(1, 0, 0).index] = state
            }
        }
        return session.world.chunks.update(ChunkPosition(next++, 0), ChunkData(blocks = blocks), false)
    }

    private fun read(data: ByteArray) = read(session, data)
    private fun read(session: PlaySession, data: ByteArray) = HeightmapReader.read(ChunkFormatTestUtil.buffer(session, data), session.world.dimension.height)

    fun `values are heights above min y`() {
        val chunk = chunk()
        val data = concat(bytes("01 04 25"), long(0x0000000000010280), long(1), ByteArray(35 * 8))
        chunk.heightmaps.apply(read(data))

        val map = chunk.heightmaps[4]!!
        assertEquals(map[0], 128)
        assertEquals(map[1], 129)
        assertEquals(map[7], 1)
        assertEquals(map[2], 0)
        assertEquals(chunk.heightmaps[1]!![0], 0)
        assertEquals(chunk.heightmaps[5]!![0], 0)
    }

    fun `wrong length is recomputed from the blocks`() {
        val chunk = chunk(IT.BLOCK_1)
        chunk.heightmaps.apply(read(concat(bytes("01 04 24"), ByteArray(36 * 8))))

        assertEquals(chunk.heightmaps[4]!![1], 65)
        assertEquals(chunk.heightmaps[4]!![0], 0)
    }

    fun `type zero is recomputed with its own rule`() {
        val chunk = chunk(IT.REGISTRIES.block["minecraft:water"]!!.states.default)
        chunk.heightmaps.apply(read(concat(bytes("02 00 24"), ByteArray(36 * 8), bytes("02 24"), ByteArray(36 * 8))))

        assertEquals(chunk.heightmaps[0]!![1], 65)
        assertEquals(chunk.heightmaps[2]!![1], 0)
    }

    fun `recompute keeps old values in columns without a matching block`() {
        val chunk = chunk(IT.BLOCK_1)
        chunk.heightmaps[4]!![0] = 129
        chunk.heightmaps[4]!![2] = 70
        chunk.heightmaps.apply(read(concat(bytes("01 04 24"), ByteArray(36 * 8))))

        assertEquals(chunk.heightmaps[4]!![1], 65)
        assertEquals(chunk.heightmaps[4]!![0], 129)
        assertEquals(chunk.heightmaps[4]!![2], 70)
    }

    fun `motion maps test air variants by tag and read empty sections as air`() {
        val granite = IT.REGISTRIES.blockState.forceGet(2)!!
        for (variant in listOf("air", "cave_air", "void_air")) {
            val block = IT.REGISTRIES.block[minecraft(variant)]!!
            val session = ChunkFormatTestUtil.session()
            session.registries.parent = IT.REGISTRIES
            val motion = Tag(setOf(block))
            session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList<Block>(mapOf(ChunkHeightmaps.TAG_MOTION to motion, ChunkHeightmaps.TAG_MOTION_NO_LEAVES to motion))).unsafeCast())
            val cave = IT.REGISTRIES.block[minecraft("cave_air")]!!.states.default
            val blocks = arrayOfNulls<Array<BlockState?>?>(session.world.dimension.sections)
            blocks[4] = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).also {
                it[InSectionPosition(1, 0, 0).index] = granite
                if (variant != "air") it[InSectionPosition(2, 5, 0).index] = block.states.default
                for (y in 0..15) it[InSectionPosition(3, y, 0).index] = granite
            }
            blocks[3] = Array(ChunkSize.BLOCKS_PER_SECTION) { cave }
            val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(blocks = blocks), false)
            chunk.heightmaps.apply(read(session, concat(bytes("02 01 24"), ByteArray(36 * 8), bytes("04 24"), ByteArray(36 * 8))))

            assertEquals((0..3).map { chunk.heightmaps[1]!![it] }, listOf(0, 65, 0, 80), variant)
            val motionHeights = (0..3).map { chunk.heightmaps[4]!![it] }
            if (variant == "air") assertEquals(motionHeights, listOf(80, 80, 80, 64), variant) else assertEquals(motionHeights, listOf(0, 0, 70, 0), variant)

            val empty = session.world.chunks.update(ChunkPosition(1, 0), ChunkData(blocks = arrayOfNulls(session.world.dimension.sections)), false)
            empty.heightmaps.apply(read(session, concat(bytes("01 04 24"), ByteArray(36 * 8))))
            assertEquals(empty.heightmaps[4]!!.toList(), List(256) { 0 }, variant)
        }
    }

    fun `unknown type id reads as world surface`() {
        val chunk = chunk()
        val data = concat(bytes("01 09 25"), long(1), ByteArray(36 * 8))
        val maps = read(data)

        assertEquals(maps.keys, setOf(0))
        chunk.heightmaps.apply(maps)
        assertEquals(chunk.heightmaps[0]!![0], 1)
    }

    fun `omitted type keeps its values`() {
        val chunk = chunk()
        chunk.heightmaps[1]!![4] = 7
        chunk.heightmaps.apply(read(concat(bytes("01 04 25"), long(1), ByteArray(36 * 8))))

        assertEquals(chunk.heightmaps[1]!![4], 7)
        assertEquals(chunk.heightmaps[4]!![0], 1)
    }

    fun `long count above the bytes left is a decode error`() {
        val data = concat(bytes("01 04 FF FF FF FF 0F"), ByteArray(8))
        assertEquals(runCatching { read(data) }.exceptionOrNull() != null, true)
    }

    fun `debug overlay computes types zero and two`() {
        val chunk = chunk(IT.BLOCK_1)
        assertNull(chunk.heightmaps[0])
        assertNull(chunk.heightmaps[2])
        chunk.heightmaps.computeOverlay()
        for (type in intArrayOf(0, 2)) {
            val map = chunk.heightmaps[type]!!
            assertEquals(map[1], 65)
            for (index in map.indices) if (index != 1) assertEquals(map[index], 0)
        }
    }

    fun `debug overlay updates after a block edit`() {
        val chunk = chunk(IT.BLOCK_1)
        chunk.heightmaps.updateOverlay()
        for (type in intArrayOf(0, 2)) {
            assertEquals(chunk.heightmaps[type]!![1], 65)
            assertEquals(chunk.heightmaps[type]!![2], 0)
        }

        chunk[InChunkPosition(2, 0, 0)] = IT.BLOCK_1
        chunk.heightmaps.updateOverlay()
        for (type in intArrayOf(0, 2)) {
            assertEquals(chunk.heightmaps[type]!![1], 65)
            assertEquals(chunk.heightmaps[type]!![2], 65)
        }
    }

    fun `columns outside the coordinate limit use sea level plus one`() {
        val world = session.world
        assertEquals(Precipitation.height(world, 30_000_000, 0), world.seaLevel + 1)
        assertEquals(Precipitation.height(world, 0, -30_000_001), world.seaLevel + 1)
        assertEquals(Precipitation.height(world, 29_999_999, 0), world.dimension.minY)
    }

    fun `rain test requires sky visibility`() {
        val dimension = DimensionProperties(minY = 0, height = 16)
        val session = createSession(dimension = dimension)
        val world = session.world
        world.dimension = world.dimension.copy(light = true, skyLight = true)
        val rain = Biome(minecraft("rainy"), 0.5f, 0.5f, precipitation = BiomePrecipitation.RAIN)
        val blocks = arrayOfNulls<Array<BlockState?>?>(dimension.sections)
        blocks[0] = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).also { it[InSectionPosition(15, 0, 15).index] = IT.BLOCK_1 }
        val heights = IntArray(256).also {
            it[0] = 2
            it[(1 shl 4) or 1] = 2
        }
        world.chunks.update(ChunkPosition(0, 0), ChunkData(blocks = blocks, biomeSource = DummyBiomeSource(rain), heightmaps = mapOf(4 to heights)), false)
        world.weather = WorldWeather.SUNNY.withRain(1.0f)

        val light = ByteArray(LightData.ARRAY_SIZE) { 0xFF.toByte() }
        for (y in 0 until 16) light[y * 128] = (light[y * 128].toInt() and 0xF0).toByte()
        world.lightTasks.chunk(ChunkPosition(0, 0), LightData(BitSet().apply { set(1) }, BitSet(), BitSet(), BitSet(), listOf(light), emptyList()))
        world.lightTasks.frame()

        val player = createPlayer(session)
        player.forceTeleport(Vec3d(0.5, 2.0, 0.5))
        assertFalse(player.inRain)
        player.forceTeleport(Vec3d(1.5, 2.0, 1.5))
        assertTrue(player.inRain)
    }

    fun `unloaded chunks have no precipitation`() {
        val session = ChunkFormatTestUtil.session()
        val plains = Biome(minecraft("plains"), 0.8f, 0.4f, hasPrecipitation = true)
        session.registries.biome.add(0, plains)
        assertEquals(session.world.biomes[BlockPosition(1, 0, 1)], plains)
        assertNull(Precipitation.at(session.world, 1, 0, 1))
    }

    fun `heightmaps are applied before block entities`() {
        val session = ChunkFormatTestUtil.session(DimensionProperties(minY = 0, height = 16))
        val state = ProbeBlock.states.default
        session.registries.blockState.set(37839, state)
        val blocks = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).also { it[0] = state }
        val section = ChunkSectionData(1, 0, PalettedArray.of(blocks), null)
        val height = IntArray(256).also { it[0] = 123 }
        val data = ChunkData(
            sections = arrayOf(section),
            blockEntities = listOf(BlockEntityData(InChunkPosition(0, 0, 0), ChunkFormatTestUtil.blockEntityType(session, "chest"), null)),
            heightmaps = mapOf(4 to height),
        )

        val chunk = session.world.chunks.update(ChunkPosition(0, 0), data, false)

        assertEquals((chunk.getBlockEntity(InChunkPosition(0, 0, 0)) as ProbeBlockEntity).height, 123)
        assertEquals(chunk.heightmaps[4]!![0], 123)
    }

    private class ProbeBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
        var height: Int? = null

        override fun onAddedToLevel() {
            height = session.world.chunks[position.chunkPosition]?.heightmaps?.get(4)?.get(((position.z and 15) shl 4) or (position.x and 15))
        }
    }

    private object ProbeBlock : TestBlocks.TestBlock(minecraft("heightmap_probe")), BlockWithEntity<ProbeBlockEntity> {
        override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = ProbeBlockEntity(session, position, state)
    }
}
