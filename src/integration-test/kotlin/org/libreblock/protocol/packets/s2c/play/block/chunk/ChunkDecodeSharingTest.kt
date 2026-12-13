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
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.world.container.palette.PalettedContainerReader
import org.libreblock.data.world.container.palette.data.EmptyPaletteData
import org.libreblock.data.world.container.palette.data.array.ArrayPaletteData
import org.libreblock.data.world.container.palette.palettes.BiomePaletteFactory
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

/** Faster decoding of protocol/chunk-format paletted containers gives the same entries: bulk unpacking and shared single-biome containers. */
@Test(groups = ["chunk-format"])
class ChunkDecodeSharingTest {
    private val session by lazy { ChunkFormatTestUtil.session() }
    private val biomes by lazy { session.registries.biome.unsafeCast<AbstractRegistry<Biome?>>() }

    private fun shared(data: ByteArray) = PalettedContainerReader.unpack(ChunkFormatTestUtil.buffer(session, data), biomes, BiomePaletteFactory, uniform = { biome: Biome -> biome.container(BiomePaletteFactory.containerSize) })
    private fun plain(data: ByteArray) = PalettedContainerReader.unpack(ChunkFormatTestUtil.buffer(session, data), biomes, BiomePaletteFactory)

    fun `bulk unpacking equals unpacking entry by entry`() {
        val random = Random(7L)
        for (bits in 1..32) {
            val data = ArrayPaletteData(bits, 4096)
            val values = 64 / bits
            val longs = (4096 + values - 1) / values
            data.read(ChunkFormatTestUtil.buffer(session, concat(*Array(longs) { long(random.nextLong()) })))
            val bulk = IntArray(4096).also { data.get(it) }
            for (index in 0 until 4096) assertEquals(bulk[index], data.get(index), "bits $bits index $index")
            data.free()
        }
    }

    fun `bulk unpacking of a single value container is zero`() {
        val target = IntArray(4096) { 7 }
        EmptyPaletteData(4096).get(target)
        assertTrue(target.all { it == 0 })
    }

    fun `single biome sections share one container`() {
        val first = shared(bytes("00 03"))!!
        val second = shared(bytes("00 03"))!!
        assertSame(first, second)
        assertEquals(first.toList(), plain(bytes("00 03"))!!.toList())
        assertEquals(first.size, 4096)
    }

    fun `an indirect container of one biome shares its container`() {
        val data = concat(bytes("01 02 05 06"), ByteArray(64 * 8))
        val result = shared(data)!!
        assertSame(result, session.registries.biome[5]!!.container(4096))
        assertEquals(result.toList(), plain(data)!!.toList())
    }

    fun `a container of several biomes is its own`() {
        val data = concat(bytes("01 02 05 06"), long(0x5555555555555555), ByteArray(63 * 8))
        val result = shared(data)!!
        assertNotSame(result, session.registries.biome[5]!!.container(4096))
        assertEquals(result.toList(), plain(data)!!.toList())
        assertEquals(result[0]?.identifier?.path, "test_biome_6")
        assertEquals(result[1]?.identifier?.path, "test_biome_5")
    }
}
