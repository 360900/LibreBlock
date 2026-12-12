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

package org.libreblock.gui.rendering.tint

import de.bixilon.kutil.enums.inline.IntInlineSet
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.GrassColorModifiers
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.properties.size.DoubleSizeBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache
import org.libreblock.gui.rendering.tint.tints.ColorMapTint
import org.libreblock.gui.rendering.tint.tints.StaticTintProvider
import org.libreblock.gui.rendering.tint.tints.fluid.WaterParticleTintProvider
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.grass.TallGrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.DryFoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.PinkPetalsTintProvider
import org.libreblock.gui.rendering.tint.tints.plants.StemTintCalculator
import org.libreblock.gui.rendering.tint.tints.redstone.RedstoneWireTintCalculator
import org.libreblock.protocol.versions.Versions
import kotlin.test.assertEquals

class BlockAndBiomeTintTest {

    private fun dummyBlock(name: String) = object : Block(minecraft(name), BlockSettings(Versions.AUTOMATIC)) {}

    private fun state(name: String, properties: Map<org.libreblock.data.registries.blocks.properties.BlockProperty<*>, Any> = emptyMap()): BlockState {
        return BlockState(dummyBlock(name), properties, IntInlineSet())
    }

    @Test
    fun `redstone wire power tint test vectors`() {
        val expected = mapOf(
            0 to 0x4C0000,
            1 to 0x700000,
            7 to 0xAD0000,
            13 to 0xEA0600,
            14 to 0xF41B00,
            15 to 0xFF3200,
        )
        for ((power, rgb) in expected) {
            val s = state("redstone_wire", mapOf(BlockProperties.REDSTONE_POWER to power))
            assertEquals(rgb.rgb(), RedstoneWireTintCalculator.getBlockTint(s, null, BlockPosition.EMPTY, 0), "power=$power")
        }
    }

    @Test
    fun `melon and pumpkin stem age tint test vectors`() {
        val expected = mapOf(
            0 to 0x00FF00,
            3 to 0x60E70C,
            7 to 0xE0C71C,
        )
        for ((age, rgb) in expected) {
            val s = state("melon_stem", mapOf(BlockProperties.AGE to age))
            assertEquals(rgb.rgb(), StemTintCalculator.getBlockTint(s, null, BlockPosition.EMPTY, 0), "age=$age")
        }
    }

    @Test
    fun `lily pad standalone vs in-world tint`() {
        val provider = StaticTintProvider(block = 0x208030.rgb(), item = 0x71C35C.rgb())
        val s = state("lily_pad")
        assertEquals(0x71C35C.rgb(), provider.getStandaloneBlockTint(s, 0))
        assertEquals(0x208030.rgb(), provider.getBlockTint(s, null, BlockPosition.EMPTY, 0))
    }

    @Test
    fun `grass block in-world vs terrain breaking particle`() {
        val grass = GrassTintCalculator()
        val biome = Biome(minecraft("plains"), 0.8f, 0.4f, grassColor = 0x91BD59.rgb())
        val s = state(MinecraftBlocks.GRASS_BLOCK.path)
        assertEquals(0x91BD59.rgb(), grass.getBlockTint(s, biome, BlockPosition(0, 64, 0), 0))
        assertEquals(Colors.WHITE_RGB, grass.getParticleTint(s, biome, BlockPosition(0, 64, 0)))

        val fern = state("fern")
        assertEquals(0x91BD59.rgb(), grass.getParticleTint(fern, biome, BlockPosition(0, 64, 0)))
    }

    @Test
    fun `pink petals layer 0 white and layer 1 grass`() {
        val grass = GrassTintCalculator()
        val provider = PinkPetalsTintProvider(grass)
        val biome = Biome(minecraft("plains"), 0.8f, 0.4f, grassColor = 0x79C05A.rgb())
        val s = state("pink_petals")
        assertEquals(2, provider.count)
        assertEquals(Colors.WHITE_RGB, provider.getBlockTint(s, biome, BlockPosition.EMPTY, 0))
        assertEquals(0x79C05A.rgb(), provider.getBlockTint(s, biome, BlockPosition.EMPTY, 1))
        assertEquals(Colors.WHITE_RGB, provider.getParticleTint(s, biome, BlockPosition.EMPTY))
    }

    @Test
    fun `double tall grass upper half queries y minus 1`() {
        val grass = GrassTintCalculator()
        val provider = TallGrassTintCalculator(grass)
        val pos = BlockPosition(10, 65, 20)
        val upper = state("tall_grass", mapOf(DoubleSizeBlock.HALF to Halves.UPPER))
        val lower = state("tall_grass", mapOf(DoubleSizeBlock.HALF to Halves.LOWER))
        assertEquals(BlockPosition(10, 64, 20), provider.samplePosition(upper, pos))
        assertEquals(pos, provider.samplePosition(lower, pos))
    }

    @Test
    fun `water and bubble column particle tint vs untinted block`() {
        val biome = Biome(minecraft("ocean"), 0.5f, 0.5f, waterColor = 0x3F76E4.rgb())
        val s = state("water")
        assertEquals(Colors.WHITE_RGB, WaterParticleTintProvider.getBlockTint(s, biome, BlockPosition.EMPTY, 0))
        assertEquals(Colors.WHITE_RGB, WaterParticleTintProvider.getStandaloneBlockTint(s, 0))
        assertEquals(0x3F76E4.rgb(), WaterParticleTintProvider.getParticleTint(s, biome, BlockPosition.EMPTY))
        assertEquals(0x3F76E4.rgb(), WaterParticleTintProvider.getFluidTint(biome, BlockPosition.EMPTY))
    }

    @Test
    fun `colormap lookup coordinates, truncated array fallback, and biome clamping`() {
        assertEquals(32639, ColorMapTint.index(0.5, 1.0))
        assertEquals(40767, ColorMapTint.index(0.75, 0.5))
        assertEquals(65535, ColorMapTint.index(0.0, 0.0))
        assertEquals(0, ColorMapTint.index(1.0, 1.0))

        val grass = GrassTintCalculator()
        grass.pixels = IntArray(1000) { 0xFF112233.toInt() }
        assertEquals(0xFFFF00FF.toInt(), grass.lookup(0.5, 1.0))

        val full = IntArray(65536) { (0xFF shl 24) or it }
        grass.pixels = full
        assertEquals(65280, ColorMapTint.index(1.0, 0.0))
        assertEquals(0xFF00FF00.toInt(), grass.getBlockColorArgb(Biome(minecraft("hot_dry"), temperature = 2.0f, downfall = -0.5f), 0, 0))
    }

    @Test
    fun `foliage and dry foliage overrides and fallbacks`() {
        val foliage = FoliageTintCalculator()
        val dry = DryFoliageTintCalculator()
        assertEquals(0xFF48B518.toInt().rgb(), foliage.getBlockColor(null))
        assertEquals(0xFF5C3C32.toInt().rgb(), dry.getBlockColor(null))

        val custom = Biome(minecraft("custom"), 0.5f, 0.5f, foliageColor = 0x123456.rgb(), dryFoliageColor = 0x654321.rgb())
        assertEquals(0x123456.rgb(), foliage.getBlockColor(custom))
        assertEquals(0x654321.rgb(), dry.getBlockColor(custom))
    }

    @Test
    fun `dark forest grass modifier test vectors`() {
        assertEquals(0xFF507A32.toInt(), GrassColorModifiers.DARK_FOREST.modifyColor(0xFF79C05A.toInt(), 0, 0))
        assertEquals(0xFF939984.toInt(), GrassColorModifiers.DARK_FOREST.modifyColor(0xFFFFFFFF.toInt(), 0, 0))
    }

    @Test
    fun `swamp grass simplex noise test vectors`() {
        assertEquals(64, BiomeInfoNoise.perm[0])
        assertEquals(175, BiomeInfoNoise.perm[1])

        val warmNoise = BiomeInfoNoise.getValue(6734 * BiomeInfoNoise.FREQUENCY, -1801 * BiomeInfoNoise.FREQUENCY)
        assertEquals(0.35866302f, warmNoise, 1.0E-6f)
        assertEquals(0xFF6A7039.toInt(), GrassColorModifiers.SWAMP.modifyColor(0xFF000000.toInt(), 6734, -1801))

        val coldNoise = BiomeInfoNoise.getValue(6769 * BiomeInfoNoise.FREQUENCY, -1810 * BiomeInfoNoise.FREQUENCY)
        assertEquals(-0.35168198f, coldNoise, 1.0E-6f)
        assertEquals(0xFF4C763C.toInt(), GrassColorModifiers.SWAMP.modifyColor(0xFF000000.toInt(), 6769, -1810))
    }

    @Test
    fun `biome blend uniform average test vector`() {
        // r = 1 -> 3x3 (9 cells): 4 cells 0xFF90C030, 5 cells 0xFF609010 -> 0xFF75A51E
        val blended = BiomeTintCache.blend(1, 0, 64, 0) { bx, _, bz ->
            val index = (bz + 1) * 3 + (bx + 1)
            if (index < 4) 0xFF90C030.toInt() else 0xFF609010.toInt()
        }
        assertEquals(0xFF75A51E.toInt(), blended)
    }

    @Test
    fun `biome tint cache`() {
        val cache = BiomeTintCache(columns = 2)
        var calls = 0
        fun get(x: Int, z: Int, color: Int) = cache.get("grass", x, 64, z) { calls++; color }

        assertEquals(0xFF112233.toInt(), get(0, 0, 0xFF112233.toInt()))
        assertEquals(0xFF112233.toInt(), get(0, 0, 0))
        assertEquals(1, calls)
        get(1, 0, -1)
        get(1, 0, -1)
        assertEquals(3, calls)

        get(16, 0, 1)
        get(0, 0, 2)
        assertEquals(3 + 1, calls)
        get(32, 0, 3)
        assertEquals(4, get(0, 0, 4))

        cache.invalidate()
        get(0, 0, 5)
        get(16, 16, 6)
        cache.invalidate(0, 0)
        assertEquals(7, get(0, 0, 7))
        assertEquals(8, get(16, 16, 8))
    }

    @Test
    fun `biome deserialization rgb encodings and bad server data rejection`() {
        val biome = Biome.deserialize(
            null, minecraft("custom"), mapOf(
                "temperature" to 0.7f,
                "downfall" to 0.8f,
                "effects" to mapOf(
                    "water_color" to "#3F76E4",
                    "grass_color" to 0x79C05A,
                    "foliage_color" to listOf(0.0, 0.5, 1.0),
                    "dry_foliage_color" to "#5C3C32",
                    "grass_color_modifier" to "dark_forest",
                ),
            ),
        )
        assertEquals(0xFF3F76E4.toInt().rgb(), biome.waterColor)
        assertEquals(0x79C05A.rgb(), biome.grassColor)
        assertEquals(0xFF007FFF.toInt().rgb(), biome.foliageColor)
        assertEquals(0xFF5C3C32.toInt().rgb(), biome.dryFoliageColor)
        assertEquals(GrassColorModifiers.DARK_FOREST, biome.grassModifier)

        assertThrows<IllegalArgumentException> {
            Biome.deserialize(null, minecraft("bad"), mapOf("effects" to mapOf("water_color" to "#12345")))
        }
        assertThrows<IllegalArgumentException> {
            Biome.deserialize(null, minecraft("bad"), mapOf("effects" to mapOf("grass_color_modifier" to "bogus")))
        }
    }
}
