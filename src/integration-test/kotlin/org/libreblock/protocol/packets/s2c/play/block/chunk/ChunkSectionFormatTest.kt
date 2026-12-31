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
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.repeat
import org.libreblock.data.world.container.block.occlusion.FaceVisibility
import org.libreblock.data.world.container.block.occlusion.SectionOcclusionTracer
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["chunk-format"])
class ChunkSectionFormatTest {
    private val dimension = DimensionProperties(minY = 0, height = 16)
    private val session by lazy { ChunkFormatTestUtil.session(dimension) }

    private fun read(data: ByteArray) = ChunkPacketUtil.readSections(ChunkFormatTestUtil.buffer(session, data), dimension)[0]

    private fun blockData(): ByteArray = concat(long(0x0000000300020001), long(0x0000000000000001), ByteArray(1022 * 8))
    private fun biomeData(): ByteArray = concat(long(0x0100000000000043), long(0x0000000000000002), ByteArray(454 * 8))

    fun `single value section`() {
        val section = read(bytes("10 00 00 00 00 01 00 00"))

        assertEquals(section.nonAirCount, 4096)
        assertEquals(section.fluidCount, 0)
        assertEquals(section.blocks!![0]!!.block.identifier.path, "stone")
        assertEquals(section.blocks!![4095]!!.block.identifier.path, "stone")
        assertEquals(section.biomes!![0]!!.identifier.path, "test_biome_0")
    }

    fun `empty section`() {
        val section = read(bytes("00 00 00 00 00 00 00 00"))

        assertEquals(section.nonAirCount, 0)
        assertNull(section.blocks)
        assertEquals(section.biomes!![0]!!.identifier.path, "test_biome_0")
    }

    fun `non air count zero hides the container`() {
        val section = read(bytes("00 00 00 00 00 01 00 00"))
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(sections = arrayOf(section)), false)

        assertEquals(section.nonAirCount, 0)
        assertNull(chunk.sections[0]!!.blocks[InSectionPosition(0, 0, 0)])
    }

    fun `hidden section has no opaque blocks`() {
        val chunk = session.world.chunks.update(ChunkPosition(3, 0), ChunkData(sections = arrayOf(read(bytes("00 00 00 00 00 01 00 00")))), false)
        val blocks = chunk.sections[0]!!.blocks

        assertEquals(blocks.fullOpaqueCount, 0)
        assertFalse(blocks.fullOpaque[0])
        assertEquals(SectionOcclusionTracer.calculateVisibility(blocks), FaceVisibility.ALL)
    }

    fun `block change in a hidden section compares with the stored state`() {
        val stone = session.registries.blockState.forceGet(1)!!
        val granite = session.registries.blockState.forceGet(2)!!
        val hidden = bytes("00 00 00 00 00 01 00 00")

        val same = session.world.chunks.update(ChunkPosition(4, 0), ChunkData(sections = arrayOf(read(hidden))), false).sections[0]!!
        assertFalse(same.setBlock(InSectionPosition(0, 0, 0), null))
        assertFalse(same.setBlock(InSectionPosition(0, 0, 0), stone))
        assertEquals(same.blocks.count, 0)
        assertTrue(same.blocks.isEmpty)
        assertNull(same.blocks[InSectionPosition(5, 5, 5)])

        val other = session.world.chunks.update(ChunkPosition(5, 0), ChunkData(sections = arrayOf(read(hidden))), false).sections[0]!!
        assertEquals(other.blocks.set(InSectionPosition(0, 0, 0), granite), stone)
        assertEquals(other.blocks.count, 0)
        assertNull(other.blocks[InSectionPosition(0, 0, 0)])

        val empty = session.world.chunks.update(ChunkPosition(11, 0), ChunkData(sections = arrayOf(read(bytes("00 00 00 00 00 00 00 00")))), false).sections[0]!!
        assertTrue(empty.setBlock(InSectionPosition(0, 0, 0), granite))
        assertEquals(empty.blocks.count, 1)
        assertEquals(empty.blocks[InSectionPosition(0, 0, 0)], granite)
    }

    fun `block changes adjust the sent counts by one`() {
        val stone = session.registries.blockState.forceGet(1)!!
        val water = IT.REGISTRIES.block["minecraft:water"]!!.states.default

        val hidden = session.world.chunks.update(ChunkPosition(8, 0), ChunkData(sections = arrayOf(read(bytes("00 00 00 05 00 01 00 00")))), false).sections[0]!!.blocks
        assertEquals(hidden.fluidCount, 5)
        hidden[InSectionPosition(0, 0, 0)] = water
        assertEquals(hidden.count, 0)
        assertEquals(hidden.fluidCount, 6)

        val negative = session.world.chunks.update(ChunkPosition(9, 0), ChunkData(sections = arrayOf(read(bytes("FF FF 00 00 00 00 00 00")))), false).sections[0]!!.blocks
        negative[InSectionPosition(0, 0, 0)] = stone
        assertEquals(negative.count, 0)
        assertNull(negative[InSectionPosition(0, 0, 0)])
    }

    fun `count reaching zero keeps the content`() {
        val stone = session.registries.blockState.forceGet(1)!!
        val blocks = session.world.chunks.update(ChunkPosition(10, 0), ChunkData(sections = arrayOf(read(bytes("00 01 00 00 00 01 00 00")))), false).sections[0]!!.blocks

        blocks[InSectionPosition(0, 0, 0)] = null
        assertEquals(blocks.count, 0)
        assertNull(blocks[InSectionPosition(1, 0, 0)])

        blocks[InSectionPosition(0, 0, 0)] = stone
        assertEquals(blocks.count, 1)
        assertEquals(blocks[InSectionPosition(1, 0, 0)], stone)
    }

    fun `nonzero count with only air is not empty`() {
        for ((x, count) in listOf(6 to "00 01", 7 to "FF FF")) {
            val chunk = session.world.chunks.update(ChunkPosition(x, 0), ChunkData(sections = arrayOf(read(bytes("$count 00 00 00 00 00 00")))), false)
            val blocks = chunk.sections[0]!!.blocks

            assertFalse(blocks.isEmpty)
            assertNull(blocks[InSectionPosition(0, 0, 0)])
        }
    }

    fun `resending a hidden section makes its blocks and bounds available`() {
        val position = ChunkPosition(2, 0)
        val hidden = session.world.chunks.update(position, ChunkData(sections = arrayOf(read(bytes("00 00 00 00 00 01 00 00")))), false)
        val blocks = hidden.sections[0]!!.blocks
        assertNull(blocks[InSectionPosition(0, 0, 0)])

        session.world.chunks.update(position, ChunkData(sections = arrayOf(read(bytes("10 00 00 00 00 01 00 00")))), false)
        assertEquals(blocks[InSectionPosition(0, 0, 0)]!!.block.identifier.path, "stone")
        assertEquals(blocks.minPosition, InSectionPosition(0, 0, 0))
        assertEquals(blocks.maxPosition, InSectionPosition(15, 15, 15))
    }

    fun `indirect section`() {
        val data = concat(
            bytes("01 00 00 00 04 02 00 01"),
            repeat("11 11 11 11 11 11 11 11", 16),
            ByteArray(240 * 8),
            bytes("01 02 00 27"),
            repeat("AA AA AA AA AA AA AA AA", 64),
        )
        val section = read(data)

        assertEquals(section.nonAirCount, 256)
        assertEquals(section.blocks!![0]!!.block.identifier.path, "stone")
        assertNull(section.blocks!![256])
        assertEquals(section.biomes!![0]!!.identifier.path, "test_biome_0")
        assertEquals(section.biomes!![1]!!.identifier.path, "test_biome_39")
        assertEquals(section.biomes!![16]!!.identifier.path, "test_biome_0")
        assertEquals(section.biomes!![17]!!.identifier.path, "test_biome_39")
    }

    fun `bits per entry two still reads four`() {
        val data = concat(
            bytes("01 00 00 00 02 02 00 01"),
            repeat("11 11 11 11 11 11 11 11", 16),
            ByteArray(240 * 8),
            bytes("01 02 00 27"),
            repeat("AA AA AA AA AA AA AA AA", 64),
        )
        val section = read(data)

        assertEquals(section.nonAirCount, 256)
        assertEquals(section.blocks!![0]!!.block.identifier.path, "stone")
        assertNull(section.blocks!![256])
    }

    fun `indirect five bit section`() {
        val data = concat(
            bytes("00 03 00 00 05 03 00 01 02"),
            long(0x0000000000000041),
            long(0x0000000000000002),
            ByteArray(340 * 8),
            bytes("00 00"),
        )
        val section = read(data)

        assertEquals(section.nonAirCount, 3)
        assertEquals(section.blocks!![0]!!.block.identifier.path, "stone")
        assertEquals(section.blocks!![1]!!.block.identifier.path, "granite")
        assertEquals(section.blocks!![12]!!.block.identifier.path, "granite")
        assertNull(section.blocks!![2])
    }

    fun `direct section`() {
        val data = concat(
            bytes("00 04 00 00 10"),
            blockData(),
            bytes("09"),
            biomeData(),
        )
        val section = read(data)

        assertEquals(section.nonAirCount, 4)
        assertEquals(section.blocks!![0]!!.block.identifier.path, "stone")
        assertEquals(section.blocks!![1]!!.block.identifier.path, "granite")
        assertEquals(section.blocks!![2]!!.block.identifier.path, "polished_granite")
        assertNull(section.blocks!![3])
        assertEquals(section.blocks!![4]!!.block.identifier.path, "stone")
        assertEquals(section.biomes!![0]!!.identifier.path, "test_biome_67")
        assertEquals(section.biomes!![8]!!.identifier.path, "test_biome_1")
        assertEquals(section.biomes!![9]!!.identifier.path, "test_biome_2")
    }

    fun `direct section with other sent bit counts`() {
        for (blocks in listOf("0F", "FF")) {
            for (biomes in listOf("FF", "7F")) {
                val data = concat(bytes("00 04 00 00 $blocks"), blockData(), bytes(biomes), biomeData())
                val section = read(data)
                assertEquals(section.blocks!![4]!!.block.identifier.path, "stone", "$blocks $biomes")
                assertEquals(section.biomes!![8]!!.identifier.path, "test_biome_1", "$blocks $biomes")
            }
        }
    }

    fun `fluid count gates fluid detection`() {
        val section = read(bytes("00 00 00 00 00 01 00 00"))
        val chunk = session.world.chunks.update(ChunkPosition(5, 0), ChunkData(sections = arrayOf(section)), false)
        val aabb = AABB(80.0, 0.0, 0.0, 81.0, 1.0, 1.0)

        chunk.sections[0]!!.blocks.overrideCounts(1, 0)
        assertEquals(session.world.hasFluid(aabb), false)

        chunk.sections[0]!!.blocks.overrideCounts(0, 1)
        assertEquals(session.world.hasFluid(aabb), true)

        chunk.sections[0]!!.blocks.overrideCounts(1, 1)
        assertEquals(session.world.hasFluid(aabb), true)
    }

    fun `fluid box max corner is exclusive`() {
        val session = ChunkFormatTestUtil.session(dimension)
        val solid = session.world.chunks.update(ChunkPosition(5, 7), ChunkData(sections = arrayOf(read(bytes("10 00 00 00 00 01 00 00")))), false)
        solid.sections[0]!!.blocks.overrideCounts(1, 1)
        val box = AABB(80.0, 0.0, 127.0, 81.0, 1.0, 128.0)
        assertEquals(session.world.hasFluid(box), true)

        val outside = session.world.chunks.update(ChunkPosition(6, 7), ChunkData(sections = arrayOf(read(bytes("10 00 00 00 00 01 00 00")))), false)
        outside.sections[0]!!.blocks.overrideCounts(1, 0)
        val fluid = session.world.chunks.update(ChunkPosition(7, 7), ChunkData(sections = arrayOf(read(bytes("10 00 00 00 00 01 00 00")))), false)
        fluid.sections[0]!!.blocks.overrideCounts(1, 1)
        assertEquals(session.world.hasFluid(AABB(111.0, 0.0, 112.0, 112.0, 1.0, 113.0)), false)
        assertEquals(session.world.hasFluid(AABB(110.0, 0.0, 113.0, 111.0, 1.0, 114.0), around = 1.0), false)
        assertEquals(session.world.hasFluid(AABB(110.5, 0.0, 113.0, 111.5, 1.0, 114.0), around = 1.0), true)
    }

    fun `running out of section bytes is an error`() {
        assertEquals(runCatching { read(bytes("00 00 00 00 00 01 00")) }.exceptionOrNull() != null, true)
    }
}
