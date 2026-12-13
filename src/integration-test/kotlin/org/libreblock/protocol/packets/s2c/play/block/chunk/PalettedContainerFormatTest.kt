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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.world.container.palette.PalettedArray
import org.libreblock.data.world.container.palette.PalettedContainerReader
import org.libreblock.data.world.container.palette.palettes.BiomePaletteFactory
import org.libreblock.data.world.container.palette.palettes.BlockStatePaletteFactory
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.repeat
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["chunk-format"])
class PalettedContainerFormatTest {
    private val session by lazy { ChunkFormatTestUtil.session() }
    private val blocks = session.registries.blockState
    private val biomes = session.registries.biome.unsafeCast<AbstractRegistry<Biome?>>()

    private fun readBlock(data: ByteArray): Array<BlockState?>? = PalettedContainerReader.unpack(session.paletteBuffer(data), blocks, BlockStatePaletteFactory).also { assertCompact(it, PalettedContainerReader.compact(session.paletteBuffer(data), blocks.unsafeCast(), BlockStatePaletteFactory)) }
    private fun readBiome(data: ByteArray): Array<Biome?>? = PalettedContainerReader.unpack(session.paletteBuffer(data), biomes, BiomePaletteFactory).also { assertCompact(it, PalettedContainerReader.compact(session.paletteBuffer(data), biomes, BiomePaletteFactory)) }

    /** The palette array a chunk section keeps holds the same entries as the unpacked container */
    private fun <T> assertCompact(expected: Array<T?>?, actual: PalettedArray<T>?) {
        if (expected == null) return assertNull(actual)
        for (index in expected.indices) assertSame(actual!![index], expected[index], "entry $index")
    }

    private fun PlaySession.paletteBuffer(data: ByteArray) = ChunkFormatTestUtil.buffer(this, data)

    private fun blockData(): ByteArray = concat(
        long(0x0000000300020001),
        long(0x0000000000000001),
        ByteArray(1022 * 8),
    )

    private fun biomeData(): ByteArray = concat(
        long(0x0100000000000043),
        long(0x0000000000000002),
        ByteArray(454 * 8),
    )

    fun `direct block container uses the global bit count`() {
        val data = concat(bytes("10"), blockData())
        val result = readBlock(data)!!

        assertEquals(result[0]?.block?.identifier?.path, "stone")
        assertEquals(result[1]?.block?.identifier?.path, "granite")
        assertEquals(result[2]?.block?.identifier?.path, "polished_granite")
        assertNull(result[3])
        assertEquals(result[4]?.block?.identifier?.path, "stone")
        assertNull(result[5])
    }

    fun `bits per entry above eight is direct for blocks`() {
        for (bits in listOf("0F", "FF")) {
            val result = readBlock(concat(bytes(bits), blockData()))!!
            assertEquals(result[1]?.block?.identifier?.path, "granite", "bits $bits")
        }
    }

    fun `a one biome registry has no direct data longs`() {
        val biome = session.registries.biome[0]!!
        val registry = object : AbstractRegistry<Biome?> {
            override var parent: AbstractRegistry<Biome?>? = null
            override val size = 1
            override fun get(any: Any?) = getOrNull(any as Int)
            override fun getOrNull(id: Int) = if (id == 0) biome else null
            override fun contains(id: Int) = id == 0
            override fun getId(value: Biome?) = 0
            override fun add(identifier: org.libreblock.data.registries.identified.ResourceLocation, id: Int?, data: de.bixilon.kutil.json.JsonObject, version: org.libreblock.protocol.versions.Version, registries: org.libreblock.data.registries.registries.Registries?) = null
            override fun noParentIterator() = listOf(biome).iterator()
            override fun clear() = Unit
        }
        val result = PalettedContainerReader.unpack(session.paletteBuffer(bytes("09")), registry, BiomePaletteFactory)!!

        assertEquals(result[0]?.identifier?.path, "test_biome_0")
        assertEquals(result[4095]?.identifier?.path, "test_biome_0")
    }

    fun `direct biome container uses the global bit count`() {
        val result = readBiome(concat(bytes("09"), biomeData()))!!

        assertEquals(result[0]?.identifier?.path, "test_biome_67")
        assertEquals(result[8]?.identifier?.path, "test_biome_1")
        assertEquals(result[9]?.identifier?.path, "test_biome_2")
        assertEquals(result[10]?.identifier?.path, "test_biome_0")
    }

    fun `biome direct values use the global bit count`() {
        for (bits in listOf("FF", "7F")) {
            val result = readBiome(concat(bytes(bits), biomeData()))!!
            assertEquals(result[8]?.identifier?.path, "test_biome_1", "bits $bits")
        }
    }

    fun `biome seven is indirect in 26_4`() {
        val data = concat(bytes("07"), bytes("01"), bytes("00"), biomeData(), ByteArray(2))
        val error = runCatching { readBiome(data) }.exceptionOrNull()

        assertTrue(error != null)
    }

    fun `indirect four bits`() {
        val data = concat(
            bytes("04"),
            bytes("02 00 01"),
            repeat("11 11 11 11 11 11 11 11", 16),
            ByteArray(240 * 8),
        )
        val result = readBlock(data)!!

        assertEquals(result[0]?.block?.identifier?.path, "stone")
        assertEquals(result[255]?.block?.identifier?.path, "stone")
        assertNull(result[256])
        assertNull(result[4095])
    }

    fun `bits per entry one to three read as four`() {
        for (bits in listOf("01", "02", "03")) {
            val data = concat(
                bytes(bits),
                bytes("02 00 01"),
                repeat("11 11 11 11 11 11 11 11", 16),
                ByteArray(240 * 8),
            )
            val result = readBlock(data)!!
            assertEquals(result[0]?.block?.identifier?.path, "stone", "bits $bits")
            assertEquals(result[1]?.block?.identifier?.path, "stone", "bits $bits")
            assertNull(result[256], "bits $bits")
        }
    }

    fun `indirect five bits`() {
        val data = concat(
            bytes("05"),
            bytes("03 00 01 02"),
            long(0x0000000000000041),
            long(0x0000000000000002),
            ByteArray(340 * 8),
        )
        val result = readBlock(data)!!

        assertEquals(result[0]?.block?.identifier?.path, "stone")
        assertEquals(result[1]?.block?.identifier?.path, "granite")
        assertEquals(result[12]?.block?.identifier?.path, "granite")
        assertNull(result[2])
    }

    fun `indirect biome one bit`() {
        val data = concat(
            bytes("01"),
            bytes("02 00 27"),
            repeat("AA AA AA AA AA AA AA AA", 64),
        )
        val result = readBiome(data)!!

        assertEquals(result[0]?.identifier?.path, "test_biome_0")
        assertEquals(result[1]?.identifier?.path, "test_biome_39")
        assertEquals(result[2]?.identifier?.path, "test_biome_0")
    }

    fun `block palette above sixteen ids is a decode error`() {
        val data = concat(bytes("04"), bytes("11"), ByteArray(17), ByteArray(256 * 8))
        assertTrue(runCatching { readBlock(data) }.exceptionOrNull() != null)
    }

    fun `biome palette above two ids at one bit is a decode error`() {
        val data = concat(bytes("01"), bytes("03 00 01 02"), ByteArray(64 * 8))
        assertTrue(runCatching { readBiome(data) }.exceptionOrNull() != null)
    }

    fun `biome palette above sixteen ids at four bits is a decode error`() {
        val data = concat(bytes("04"), bytes("11"), ByteArray(17), ByteArray(256 * 8))
        assertTrue(runCatching { readBiome(data) }.exceptionOrNull() != null)
    }

    fun `indirect palettes with five to eight bits accept any length`() {
        val data = concat(bytes("05"), bytes("28"), repeat("01", 40), ByteArray(342 * 8))
        val result = readBlock(data)!!
        assertEquals(result[0]?.block?.identifier?.path, "stone")
        assertEquals(result[31]?.block?.identifier?.path, "stone")
    }

    fun `negative palette length reads no ids`() {
        val data = concat(bytes("05"), bytes("FF FF FF FF 0F"), ByteArray(342 * 8))
        assertTrue(runCatching { readBlock(data) }.exceptionOrNull() != null)
    }

    fun `unknown palette id is a decode error`() {
        val data = concat(bytes("04"), bytes("02 00 01"), ByteArray(256 * 8))
        // 0 and 1 exist; use an unknown id
        assertTrue(runCatching { readBlock(concat(bytes("04"), bytes("01"), bytes("FF FF FF FF 0F"), ByteArray(256 * 8))) }.exceptionOrNull() != null)
    }
}
