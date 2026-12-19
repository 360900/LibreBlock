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

package org.libreblock.gui.rendering.chunk.mesher.light

import de.bixilon.kutil.enums.inline.IntInlineSet
import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.building.StairsBlock
import org.libreblock.data.registries.blocks.types.properties.size.DoubleSizeBlock
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.blend
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil.pack
import org.libreblock.protocol.versions.Versions
import java.util.*
import kotlin.test.assertEquals

class TerrainLightUtilTest {

    @Test
    fun `a dark neighbour counts as the centre`() {
        val centre = pack(0, 15)
        assertEquals(blend(pack(0, 15), pack(0, 15), 0, centre), pack(0, 15))
    }

    @Test
    fun `a neighbour without sky takes the centre sky`() {
        assertEquals(240, TerrainLightUtil.sky(blend(pack(0, 15), pack(0, 15), pack(3, 0), pack(0, 15))))
    }

    @Test
    fun `no substitution around a dim centre`() {
        val result = blend(0, 0, 0, pack(2, 2))
        assertEquals(8, TerrainLightUtil.block(result))
        assertEquals(8, TerrainLightUtil.sky(result))
    }

    @Test
    fun `element light emission 15`() {
        assertEquals(pack(15, 15), TerrainLightUtil.emit(pack(2, 4), 15))
        assertEquals(pack(2, 4), TerrainLightUtil.emit(pack(2, 4), 0))
    }

    @Test
    fun `cardinal shades`() {
        assertEquals(127, (CardinalLight.DEFAULT[Directions.DOWN] * 255.0f).toInt())
        assertEquals(255, (CardinalLight.DEFAULT[Directions.UP] * 255.0f).toInt())
        assertEquals(204, (CardinalLight.DEFAULT[Directions.NORTH] * 255.0f).toInt())
        assertEquals(153, (CardinalLight.DEFAULT[Directions.WEST] * 255.0f).toInt())
        assertEquals(0.9f, CardinalLight.NETHER[Directions.DOWN])
    }

    @Test
    fun `position seeds`() {
        assertEquals(0L, BlockPositionUtil.generatePositionHash(0, 0, 0))
        assertEquals(16142L, BlockPositionUtil.generatePositionHash(0, 5, 0))
        val x = 1_000_000
        var s = (x * 3129871).toLong() xor (0 * 116129781L) xor 0L
        s = s * s * 42317861L + s * 11L
        assertEquals(s shr 16, BlockPositionUtil.generatePositionHash(x, 0, 0))
    }

    @Test
    fun `weighted lists of four use the top bits of a 31-bit draw`() {
        for (seed in longArrayOf(0L, 16142L, -123456789L)) {
            var state = (seed xor 25214903917L) and ((1L shl 48) - 1)
            state = (state * 25214903917L + 11L) and ((1L shl 48) - 1)
            val draw = (state ushr 17).toInt()
            assertEquals(((4L * draw) shr 31).toInt(), Random(seed).nextInt(4))
        }
    }

    @Test
    fun `random offsets snap to fifteenths`() {
        assertEquals(0.2f, TerrainSeeds.quantize(0.21f), 0.0001f)
        assertEquals(-0.2f, TerrainSeeds.quantize(-0.19f), 0.0001f)
        assertEquals(0.0f, TerrainSeeds.quantize(0.01f))
    }

    @Test
    fun `doors and double plants use the y of their lower half for the seed`() {
        fun state(id: String) = BlockState(TestBlock(id), mapOf(DoubleSizeBlock.HALF to Halves.UPPER), IntInlineSet())
        val position = BlockPosition(10, 65, 10)
        assertEquals(BlockPosition(10, 64, 10), TerrainSeeds.seedPosition(state("tall_seagrass"), position))
        assertEquals(BlockPosition(10, 64, 10), TerrainSeeds.seedPosition(state("pitcher_plant"), position))
        assertEquals(BlockPosition(10, 64, 10), TerrainSeeds.seedPosition(state("small_dripleaf"), position))
        assertEquals(BlockPosition(10, 64, 10), TerrainSeeds.seedPosition(state("pitcher_crop"), position))
        assertEquals(BlockPosition(10, 64, 10), TerrainSeeds.seedPosition(BlockState(TestBlock("tall_grass"), mapOf(DoubleSizeBlock.HALF to Halves.UPPER), IntInlineSet()), position))
        assertEquals(BlockPosition(10, 65, 10), TerrainSeeds.seedPosition(BlockState(TestBlock("tall_seagrass"), mapOf(DoubleSizeBlock.HALF to Halves.LOWER), IntInlineSet()), position))
        assertEquals(BlockPosition(10, 64, 10), TerrainSeeds.seedPosition(state("oak_door"), position))
        assertEquals(BlockPosition(10, 65, 10), TerrainSeeds.seedPosition(BlockState(TestBlock("oak_stairs"), mapOf(StairsBlock.HALF to Halves.UPPER), IntInlineSet()), position))
        assertEquals(BlockPosition(10, 65, 10), TerrainSeeds.seedPosition(BlockState(TestBlock("oak_trapdoor"), mapOf(StairsBlock.HALF to Halves.UPPER), IntInlineSet()), position))
    }

    private class TestBlock(id: String) : Block(minecraft(id), BlockSettings(Versions.AUTOMATIC))
}
