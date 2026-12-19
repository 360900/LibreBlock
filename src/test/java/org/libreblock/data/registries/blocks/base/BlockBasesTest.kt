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

package org.libreblock.data.registries.blocks.base

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.types.air.AirBlock
import org.libreblock.data.registries.blocks.types.fluid.LavaFluidBlock
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock
import org.libreblock.data.registries.blocks.types.fluid.water.WaterFluidBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.versions.Versions
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Test vectors of spec `block/properties`. */
class BlockBasesTest {
    private fun base(name: String) = BlockBases[minecraft(name)]!!

    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }

    @Test
    fun `all blocks loaded`() {
        assertEquals(1311, BlockBases.bases.size)
    }

    @Test
    fun unbreakable() {
        val bedrock = base("bedrock")
        assertTrue(bedrock.unbreakable)
        assertEquals(3600000.0f, bedrock.resistance)
        assertEquals(0.0f, bedrock.breakProgress(100.0f, true))
        assertEquals(-1.0f, base("moving_piston").destroyTime)
        assertEquals(0.0f, base("moving_piston").resistance)
        assertEquals(3600000.75f, base("barrier").resistance)
    }

    @Test
    fun `break progress`() {
        assertEquals(Float.POSITIVE_INFINITY, base("short_grass").breakProgress(1.0f, false))
        assertEquals(1.0f / 1.5f / 100, base("stone").breakProgress(1.0f, false))
        assertEquals(1.0f / 0.5f / 30, base("dirt").breakProgress(1.0f, false))
    }

    @Test
    fun `stored values`() {
        assertEquals(1.0f to 0.75f, base("infested_cobblestone").let { it.destroyTime to it.resistance })
        assertEquals(1.5f to 0.75f, base("infested_deepslate").let { it.destroyTime to it.resistance })
        assertEquals(1.0f to 1.0f, base("bamboo").let { it.destroyTime to it.resistance })
        assertEquals(2.0f to 6.0f, base("petrified_oak_slab").let { it.destroyTime to it.resistance })
        assertEquals(3.0f to 6.0f, base("waxed_oxidized_cut_copper_slab").let { it.destroyTime to it.resistance })
        assertEquals(minecraft("copper"), base("waxed_oxidized_cut_copper_slab").sound[emptyMap()])
    }

    @Test
    fun movement() {
        assertEquals(0.98f, base("ice").friction)
        assertEquals(0.989f, base("blue_ice").friction)
        base("slime_block").let { assertEquals(listOf(0.8f, 1.0f, 1.0f, 1.0f), listOf(it.friction, it.speed, it.jump, it.bounce)) }
        base("soul_sand").let { assertEquals(listOf(0.6f, 0.4f, 1.0f), listOf(it.friction, it.speed, it.jump)) }
        base("honey_block").let { assertEquals(listOf(0.6f, 0.4f, 0.5f), listOf(it.friction, it.speed, it.jump)) }
        base("red_bed").let { assertEquals(0.75f to 0.5f, it.bounce to it.fallReduction) }
        base("straw_bed").let { assertEquals(0.0f to 0.0f, it.bounce to it.fallReduction) }
    }

    @Test
    fun light() {
        assertEquals(9, base("candle").light[mapOf("candles" to "3", "lit" to "true")])
        assertEquals(0, base("candle").light[mapOf("candles" to "3", "lit" to "false")])
        assertEquals(15, base("sea_pickle").light[mapOf("pickles" to "4", "waterlogged" to "true")])
        assertEquals(0, base("sea_pickle").light[mapOf("pickles" to "4", "waterlogged" to "false")])
        assertEquals(listOf(3, 7, 11), (1..3).map { base("respawn_anchor").light[mapOf("charges" to "$it")] })
        assertEquals(8, base("waxed_weathered_copper_bulb").light[mapOf("lit" to "true")])
        assertEquals(0, base("waxed_weathered_copper_bulb").light[mapOf("lit" to "false")])
        assertEquals(12, base("vault").light[mapOf("vault_state" to "unlocking")])
        assertEquals(4, base("trial_spawner").light[mapOf("trial_spawner_state" to "waiting_for_players")])
        assertEquals(0, base("trial_spawner").light[mapOf("trial_spawner_state" to "cooldown")])
        val lichen = mapOf("north" to "false", "east" to "false", "south" to "false", "west" to "false", "up" to "false", "down" to "false")
        assertEquals(7, base("glow_lichen").light[lichen + ("down" to "true")])
        assertEquals(0, base("glow_lichen").light[lichen])
        assertEquals(9, base("light").light[mapOf("level" to "9")])
        assertEquals(15, base("glowstone").light[emptyMap()])
        assertEquals(0, base("stone").light[emptyMap()])
    }

    @Test
    fun `offset seed`() {
        assertEquals(0L, RandomOffset.seed(0, 0))
        assertEquals(1883L, RandomOffset.seed(1, 0) and 0xFFF)
    }

    @Test
    fun offsets() {
        assertEquals(listOf(-0.25, (-0.2f).toDouble(), -0.25), base("short_grass").offset!![0, 0].let { listOf(it.x, it.y, it.z) })
        assertEquals(listOf(-0.125, 0.0, -0.125), base("pointed_dripstone").offset!![0, 0].let { listOf(it.x, it.y, it.z) })
        assertEquals((-0.1f).toDouble(), base("small_dripleaf").offset!![0, 0].y)
        val poppy = base("poppy").offset!![1, 0]
        assertEquals(0.1166667, poppy.x, 1.0E-6)
        assertEquals(0.0, poppy.y)
        assertEquals(-0.0166667, poppy.z, 1.0E-6)
        assertEquals(-0.1333333, base("short_grass").offset!![1, 0].y, 1.0E-6)
        assertEquals(null, base("icicle").offset)
    }

    @Test
    fun flags() {
        base("cave_air").let { assertTrue(it.air && it.replaceable && !it.occludes && it.destroyTime == 0.0f) }
        assertEquals(null, base("water").sound[emptyMap()])
        assertEquals(minecraft("stone"), base("beacon").sound[emptyMap()])
        assertEquals(minecraft("decorated_pot_cracked"), base("decorated_pot").sound[mapOf("cracked" to "true")])
        assertEquals(minecraft("decorated_pot"), base("decorated_pot").sound[mapOf("cracked" to "false")])
        assertTrue(base("snow").let { it.toolRequired && it.replaceable && it.occludes })
    }

    @Test
    @Suppress("DEPRECATION")
    fun `air and fluid hardness`() {
        val settings = BlockSettings(Versions.AUTOMATIC)
        assertEquals(0.0f, AirBlock.Air(settings = settings).hardness)
        assertEquals(0.0f, AirBlock.CaveAir(settings = settings).hardness)
        assertEquals(100.0f, WaterFluidBlock(settings = settings).hardness)
        assertEquals(100.0f, LavaFluidBlock(settings = settings).hardness)
        assertEquals(0.0f, BubbleColumnBlock(settings = settings).hardness)
    }
}
