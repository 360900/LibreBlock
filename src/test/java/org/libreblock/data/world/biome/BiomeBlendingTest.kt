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

package org.libreblock.data.world.biome

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.biomes.GrassColorModifiers
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.building.plants.DoublePlant
import org.libreblock.data.registries.blocks.types.properties.size.DoubleSizeBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttributes as A
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.environment.EnvironmentSampler
import org.libreblock.data.world.environment.Precipitation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.tint.BiomeInfoNoise
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache
import org.libreblock.gui.rendering.tint.tints.fluid.WaterTintProvider
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.grass.TallGrassTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.DryFoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.FoliageTintCalculator
import org.libreblock.gui.rendering.tint.tints.plants.PinkPetalsTintProvider
import org.libreblock.protocol.versions.Versions
import de.bixilon.kutil.enums.inline.IntInlineSet

/** Test vectors for `world/biome-blending` sections 2 through 7. */
class BiomeBlendingTest {

    @Test
    fun `dark forest grass modifier`() {
        val grass = GrassTintCalculator()
        val a = Biome(minecraft("dark_forest"), 0.7f, 0.8f, grassColor = 0x79C05A.rgb(), grassModifier = GrassColorModifiers.DARK_FOREST)
        val b = Biome(minecraft("dark_forest"), 0.7f, 0.8f, grassColor = 0x01FFFF.rgb(), grassModifier = GrassColorModifiers.DARK_FOREST)
        assertEquals(0xFF507A32.toInt(), grass.getBlockColorArgb(a, 0, 0))
        assertEquals(0xFF149984.toInt(), grass.getBlockColorArgb(b, 0, 0))
    }

    @Test
    fun `swamp grass modifier ignores grass_color and uses biome info simplex noise`() {
        val grass = GrassTintCalculator()
        val swamp = Biome(minecraft("swamp"), 0.8f, 0.9f, grassColor = 0x112233.rgb(), grassModifier = GrassColorModifiers.SWAMP)

        assertEquals(0.0f, Precipitation.BIOME_INFO.value(0.0, 0.0))
        assertEquals(0xFF6A7039.toInt(), grass.getBlockColorArgb(swamp, 0, 0))

        assertEquals(-0.417389f, Precipitation.BIOME_INFO.value(-2248 * 0.0225, 600 * 0.0225), 1.0e-5f)
        assertEquals(-0.417389f, BiomeInfoNoise.getValue(-2248 * 0.0225, 600 * 0.0225), 1.0e-5f)
        assertEquals(0xFF4C763C.toInt(), grass.getBlockColorArgb(swamp, -2248, 600))

        assertEquals(0.394433f, Precipitation.BIOME_INFO.value(-2239 * 0.0225, 602 * 0.0225), 1.0e-5f)
        assertEquals(0.394433f, BiomeInfoNoise.getValue(-2239 * 0.0225, 602 * 0.0225), 1.0e-5f)
        assertEquals(0xFF6A7039.toInt(), grass.getBlockColorArgb(swamp, -2239, 602))
    }

    @Test
    fun `simplex LCG permutation pins`() {
        assertEquals(117, Precipitation.HEIGHT.permutation[0])
        assertEquals(64, Precipitation.BIOME_INFO.permutation[0])
        assertEquals(175, Precipitation.BIOME_INFO.permutation[1])
        assertEquals(25, Precipitation.FROZEN[0].permutation[0])
    }

    @Test
    fun `foliage, dry foliage, and water resolvers`() {
        val foliage = FoliageTintCalculator().apply { pixels = IntArray(65536) { 0xFF112233.toInt() } }
        val dry = DryFoliageTintCalculator().apply { pixels = IntArray(65536) { 0xFF445566.toInt() } }
        val plain = Biome(minecraft("plains"), 0.8f, 0.4f, waterColor = 0x3F76E4.rgb())
        val overridden = Biome(minecraft("custom"), 0.8f, 0.4f, waterColor = 0x010203.rgb(), foliageColor = 0xFFABCDEF.toInt().rgb(), dryFoliageColor = 0xFF654321.toInt().rgb())

        assertEquals(0xFF112233.toInt(), foliage.getBlockColorArgb(plain))
        assertEquals(0xFFABCDEF.toInt(), foliage.getBlockColorArgb(overridden))
        assertEquals(0xFF445566.toInt(), dry.getBlockColorArgb(plain))
        assertEquals(0xFF654321.toInt(), dry.getBlockColorArgb(overridden))
        assertEquals(0x3F76E4.rgb(), WaterTintProvider.getFluidTint(plain, BlockPosition(0, 0, 0)))
        assertEquals(0x010203.rgb(), WaterTintProvider.getFluidTint(overridden, BlockPosition(0, 0, 0)))
    }

    @Test
    fun `square kernel block tint blending and alpha handling`() {
        val a = Biome(minecraft("a"), 0.5f, 0.5f, grassColor = 0x64C832.rgb())
        val b = Biome(minecraft("b"), 0.5f, 0.5f, grassColor = 0x326496.rgb())
        val grass = GrassTintCalculator()

        // Radius 1 (3x3 = 9 samples): 5 samples of a, 4 samples of b
        var calls = 0
        val blended = BiomeTintCache.blend(1, 0, 64, 0) { x, y, z ->
            calls++
            assertEquals(64, y)
            grass.getBlockColorArgb(if ((x + z) and 1 == 0) a else b, x, z)
        }
        assertEquals(9, calls)
        assertEquals(0xFF4D9B5E.toInt(), blended)

        // Radius 2 (5x5 = 25 samples) forces alpha to 255; radius 0 returns the single sample unchanged
        assertEquals(0xFF3F76E4.toInt(), BiomeTintCache.blend(2, 0, 64, 0) { _, _, _ -> 0x003F76E4 })
        assertEquals(0x003F76E4, BiomeTintCache.blend(0, 0, 64, 0) { _, _, _ -> 0x003F76E4 })
    }

    @Test
    fun `raw integer effect colors keep their alpha at radius 0`() {
        val biome = Biome.deserialize(null, minecraft("custom"), mapOf("temperature" to 0.5f, "downfall" to 0.5f, "effects" to mapOf("water_color" to 0x003F76E4, "grass_color" to 0x10203040, "foliage_color" to 0x20304050, "dry_foliage_color" to "#304050")))
        val water = WaterTintProvider.getFluidTint(biome, BlockPosition(0, 64, 0)).rgb
        assertEquals(0x003F76E4, BiomeTintCache.blend(0, 0, 64, 0) { _, _, _ -> water })
        assertEquals(0xFF3F76E4.toInt(), BiomeTintCache.blend(2, 0, 64, 0) { _, _, _ -> water })
        assertEquals(0x10203040, GrassTintCalculator().getBlockColorArgb(biome, 0, 0))
        assertEquals(0x20304050, FoliageTintCalculator().getBlockColorArgb(biome))
        assertEquals(0xFF304050.toInt(), DryFoliageTintCalculator().getBlockColorArgb(biome))
    }

    @Test
    fun `tall grass upper half samples y minus 1 and flower beds only tint layer 1`() {
        val grass = GrassTintCalculator()
        val tall = TallGrassTintCalculator(grass)
        val block = DoublePlant.TallGrass(settings = BlockSettings(Versions.AUTOMATIC))
        val upper = BlockState(block, mapOf(DoubleSizeBlock.HALF to Halves.UPPER), IntInlineSet())
        val lower = BlockState(block, mapOf(DoubleSizeBlock.HALF to Halves.LOWER), IntInlineSet())

        assertEquals(BlockPosition(10, 64, 10), tall.samplePosition(upper, BlockPosition(10, 65, 10)))
        assertEquals(BlockPosition(10, 65, 10), tall.samplePosition(lower, BlockPosition(10, 65, 10)))

        val flower = PinkPetalsTintProvider(grass)
        val biome = Biome(minecraft("plains"), 0.5f, 0.5f, grassColor = 0x123456.rgb())
        assertEquals(2, flower.count)
        assertEquals(Colors.WHITE_RGB, flower.getBlockTint(lower, biome, BlockPosition(0, 0, 0), 0))
        assertEquals(0x123456, flower.getBlockTint(lower, biome, BlockPosition(0, 0, 0), 1).rgb)
        assertEquals(Colors.WHITE_RGB, flower.getParticleTint(lower, biome, BlockPosition(0, 0, 0)))
    }

    @Test
    fun `block tint cache FIFO eviction and opaque white sentinel`() {
        val cache = BiomeTintCache(columns = 2)
        assertEquals(0xFF112233.toInt(), cache.get(this, 0, 64, 0) { 0xFF112233.toInt() })
        assertEquals(0xFF112233.toInt(), cache.get(this, 0, 64, 0) { 0xFF999999.toInt() })

        // Opaque white (-1) collides with the uncached sentinel and recomputes every lookup
        var whiteCalls = 0
        assertEquals(-1, cache.get(this, 1, 64, 0) { whiteCalls++; -1 })
        assertEquals(-1, cache.get(this, 1, 64, 0) { whiteCalls++; -1 })
        assertEquals(2, whiteCalls)

        // Adding columns 1 and 2 evicts column 0 (FIFO, no promotion on read)
        cache.get(this, 16, 64, 0) { 0xFF222222.toInt() }
        cache.get(this, 32, 64, 0) { 0xFF333333.toInt() }
        assertEquals(0xFF444444.toInt(), cache.get(this, 0, 64, 0) { 0xFF444444.toInt() })
    }

    @Test
    fun `gaussian 3d sky color blending on split world`() {
        val biomeA: AttributeMap = mapOf(A.SKY_COLOR to AttributeModifier.Override(EnvColor(1.0f, 0.0f, 0.0f)))
        val biomeB: AttributeMap = mapOf(A.SKY_COLOR to AttributeModifier.Override(EnvColor(0.0f, 0.0f, 1.0f)))
        val lookup: (Int, Int, Int) -> AttributeMap = { x, _, _ -> if (x < 4) biomeA else biomeB }

        val at4 = Environment.sampleSources(Vec3d(4.0, 4.0, 4.0), lookup)
        assertEquals(listOf(2048.0, 2048.0), at4.map { it.second })
        val sky4 = Environment.blend(A.SKY_COLOR, EnvColor.BLACK, at4)
        assertEquals(0.5f, sky4.r, 1.0e-6f)
        assertEquals(0.0f, sky4.g, 1.0e-6f)
        assertEquals(0.5f, sky4.b, 1.0e-6f)

        val at2 = Environment.sampleSources(Vec3d(2.0, 2.0, 2.0), lookup)
        assertEquals(listOf(2816.0, 1280.0), at2.map { it.second })
        val sky2 = Environment.blend(A.SKY_COLOR, EnvColor.BLACK, at2)
        assertEquals(0.6875f, sky2.r, 1.0e-6f)
        assertEquals(0.0f, sky2.g, 1.0e-6f)
        assertEquals(0.3125f, sky2.b, 1.0e-6f)
    }

    @Test
    fun `camera probe evicts unqueried water fog attribute after one skipped tick`() {
        var current = EnvColor(1.0f, 0.0f, 0.0f)
        val sampler = EnvironmentSampler { current }

        // Tick 1: query in Biome A
        sampler.tick()
        assertEquals(EnvColor(1.0f, 0.0f, 0.0f), sampler[A.WATER_FOG_COLOR, 0.5f])

        // Tick 2: do not query
        sampler.tick()

        // Tick 3: query in Biome B at partial = 0.5 -> evicted, initializes to B without blending from A
        sampler.tick()
        current = EnvColor(0.0f, 0.0f, 1.0f)
        assertEquals(EnvColor(0.0f, 0.0f, 1.0f), sampler[A.WATER_FOG_COLOR, 0.5f])
    }

    @Test
    fun `rgb attribute modifiers add, subtract, alpha_blend, multiply, and blend_to_gray`() {
        val base = EnvColor(0.6f, 0.4f, 0.2f)
        val add = AttributeModifier.parse(A.SKY_COLOR, mapOf("modifier" to "add", "argument" to listOf(0.5f, 0.1f, 0.9f)))!!
        assertEquals(EnvColor(1.0f, 0.5f, 1.0f), add.apply(base))

        val sub = AttributeModifier.parse(A.SKY_COLOR, mapOf("modifier" to "subtract", "argument" to listOf(0.2f, 0.5f, 0.1f)))!!
        val subResult = sub.apply(base) as EnvColor
        assertEquals(0.4f, subResult.r, 1.0e-6f)
        assertEquals(0.0f, subResult.g, 1.0e-6f)
        assertEquals(0.1f, subResult.b, 1.0e-6f)

        val alphaZero = AttributeModifier.AlphaBlend(EnvColor(1.0f, 1.0f, 1.0f, 0.0f))
        assertEquals(base, alphaZero.apply(base))

        // Non-probe single-biome lookup at floor(position)
        val biomeA: AttributeMap = mapOf(A.SKY_COLOR to AttributeModifier.Override(EnvColor(1.0f, 0.0f, 0.0f)))
        val biomeB: AttributeMap = mapOf(A.SKY_COLOR to AttributeModifier.Override(EnvColor(0.0f, 0.0f, 1.0f)))
        val input = EnvironmentInput(DimensionEnvironment(), null, biomes = { x, _, _ -> if (x < 4) biomeA else biomeB }, supplied = setOf(A.SKY_COLOR))
        assertEquals(EnvColor(0.0f, 0.0f, 1.0f), Environment.evaluate(A.SKY_COLOR, input, Vec3d(4.0, 4.0, 4.0), spatial = false))
    }

    @Test
    fun `precipitation height lapse and frozen temperature vectors`() {
        val temperate = Biome(minecraft("temperate"), 0.2f, 0.5f, hasPrecipitation = true)
        assertEquals(0.15f, Precipitation.temperature(temperate.temperature, false, 0, 120, 0, 63))
        assertEquals(BiomePrecipitation.RAIN, Precipitation.at(temperate, 0, 120, 0, 63))
        assertEquals(0.14875f, Precipitation.temperature(temperate.temperature, false, 0, 121, 0, 63))
        assertEquals(BiomePrecipitation.SNOW, Precipitation.at(temperate, 0, 121, 0, 63))

        assertEquals(0.401514f, Precipitation.HEIGHT.value((-738 / 8.0f).toDouble(), (197 / 8.0f).toDouble()), 1.0e-5f)
        val t118 = Precipitation.temperature(0.2f, false, -738, 118, 197, 63)
        val t116 = Precipitation.temperature(0.2f, false, -738, 116, 197, 63)
        assertEquals(0.148485f, t118, 1.0e-5f)
        assertEquals(BiomePrecipitation.SNOW, Precipitation.of(t118))
        assertEquals(0.150985f, t116, 1.0e-5f)
        assertEquals(BiomePrecipitation.RAIN, Precipitation.of(t116))

        val frozen = Biome(minecraft("frozen_ocean"), 0.0f, 0.5f, hasPrecipitation = true, frozen = true)
        assertEquals(0.2f, Precipitation.temperature(frozen.temperature, frozen.frozen, -253, 64, 68, 63))
        assertEquals(BiomePrecipitation.RAIN, Precipitation.at(frozen, -253, 64, 68, 63))

        val stack = Precipitation.stack(1.0f, 0.5f, 0.25f)
        assertEquals(0.42857146f, stack)
        assertEquals(3.0000002, (stack * 7.0f).toDouble(), 1.0e-6)

        var smallCalled = false
        assertEquals(0.0f, Precipitation.frozen(0.0f, 0.1f, -0.2f) { smallCalled = true; 0.0f })
        assertFalse(smallCalled)
        assertEquals(0.0f, Precipitation.frozen(0.0f, -0.1f, 0.5f) { 0.9f })
        assertEquals(0.2f, Precipitation.frozen(0.0f, -0.1f, 0.5f) { 0.5f })
    }
}
