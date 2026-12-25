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

package org.libreblock.data.world.environment

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.libreblock.data.world.environment.ConfiguredParticle
import org.libreblock.data.world.environment.EnvironmentAttributes as A

class AmbientAttributesTest {
    private fun biomeAttributes(name: String): AttributeMap {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val data = CorePackTable[minecraft("worldgen/biome"), minecraft(name)] as Map<String, Any>
        return Biome.deserialize(null, minecraft(name), data).attributes
    }

    private fun evalAt(
        dim: DimensionEnvironment,
        biome: AttributeMap = emptyMap(),
        clock: Long = 6000L,
    ) = EnvironmentInput(dim, dim.identifier, true, { _, _, _ -> biome }, biome.keys, clock)

    @Test
    fun `shipped dimension ambient sounds and music`() {
        val overworld = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!
        val end = DimensionEnvironment.SHIPPED[DimensionEnvironment.END]!!
        val nether = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!

        val owSounds = Environment.evaluate(A.AMBIENT_SOUNDS, evalAt(overworld), Vec3d.EMPTY)
        assertNull(owSounds.loop)
        assertEquals(AmbientMood(minecraft("ambient.cave"), 6000, 8, 2.0), owSounds.mood)
        val owMusic = Environment.evaluate(A.BACKGROUND_MUSIC, evalAt(overworld), Vec3d.EMPTY)
        assertEquals(MusicTrack(minecraft("music.game"), 12000, 24000, false), owMusic.default)
        assertEquals(MusicTrack(minecraft("music.creative"), 12000, 24000, false), owMusic.creative)
        assertNull(owMusic.underwater)

        val endMusic = Environment.evaluate(A.BACKGROUND_MUSIC, evalAt(end), Vec3d.EMPTY)
        assertEquals(MusicTrack(minecraft("music.end"), 6000, 24000, true), endMusic.default)
        assertEquals(AmbientMood(minecraft("ambient.cave"), 6000, 8, 2.0), Environment.evaluate(A.AMBIENT_SOUNDS, evalAt(end), Vec3d.EMPTY).mood)

        assertTrue(Environment.evaluate(A.WATER_EVAPORATES, evalAt(nether), Vec3d.EMPTY))
        assertEquals(ConfiguredParticle(minecraft("dripping_dripstone_lava")), Environment.evaluate(A.DEFAULT_DRIPSTONE_PARTICLE, evalAt(nether), Vec3d.EMPTY))
        assertEquals(BackgroundMusic.EMPTY, Environment.evaluate(A.BACKGROUND_MUSIC, evalAt(nether), Vec3d.EMPTY))
        assertEquals(AmbientSounds.EMPTY, Environment.evaluate(A.AMBIENT_SOUNDS, evalAt(nether), Vec3d.EMPTY))
    }

    @Test
    fun `day timeline toggles firefly bush sounds and creaking active`() {
        val overworld = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!
        for (attr in listOf(A.FIREFLY_BUSH_SOUNDS, A.CREAKING_ACTIVE)) {
            assertFalse(Environment.evaluate(attr, evalAt(overworld, clock = 12599), Vec3d.EMPTY))
            assertTrue(Environment.evaluate(attr, evalAt(overworld, clock = 12600), Vec3d.EMPTY))
            assertTrue(Environment.evaluate(attr, evalAt(overworld, clock = 23400), Vec3d.EMPTY))
            assertFalse(Environment.evaluate(attr, evalAt(overworld, clock = 23401), Vec3d.EMPTY))
            assertTrue(Environment.evaluate(attr, evalAt(overworld, clock = 24000 + 18000), Vec3d.EMPTY))
        }
    }

    @Test
    fun `shipped biome attributes and non-spatial sampling`() {
        val overworld = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!
        val nether = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!

        val pale = biomeAttributes("pale_garden")
        assertEquals(BackgroundMusic.EMPTY, Environment.evaluate(A.BACKGROUND_MUSIC, evalAt(overworld, pale), Vec3d.EMPTY))
        assertEquals(0.0f, Environment.evaluate(A.MUSIC_VOLUME, evalAt(overworld, pale), Vec3d.EMPTY))

        val ocean = biomeAttributes("ocean")
        val oceanMusic = Environment.evaluate(A.BACKGROUND_MUSIC, evalAt(overworld, ocean), Vec3d.EMPTY)
        assertEquals(minecraft("music.under_water"), oceanMusic.select(underwater = true, creative = false)?.sound)

        val frozenOcean = biomeAttributes("frozen_ocean")
        val frozenMusic = Environment.evaluate(A.BACKGROUND_MUSIC, evalAt(overworld, frozenOcean), Vec3d.EMPTY)
        assertEquals(minecraft("music.game"), frozenMusic.select(underwater = true, creative = false)?.sound)

        val desert = biomeAttributes("desert")
        val desertMusic = Environment.evaluate(A.BACKGROUND_MUSIC, evalAt(overworld, desert), Vec3d.EMPTY)
        assertEquals(minecraft("music.overworld.desert"), desertMusic.select(underwater = false, creative = true)?.sound)

        val basalt = biomeAttributes("basalt_deltas")
        val particles = Environment.evaluate(A.AMBIENT_PARTICLES, evalAt(nether, basalt), Vec3d.EMPTY)
        assertEquals(listOf(AmbientParticleEntry(minecraft("white_ash"), 0.118093334f)), particles)
        val basaltSounds = Environment.evaluate(A.AMBIENT_SOUNDS, evalAt(nether, basalt), Vec3d.EMPTY)
        assertEquals(minecraft("ambient.basalt_deltas.loop"), basaltSounds.loop)
        assertEquals(listOf(AmbientAddition(minecraft("ambient.basalt_deltas.additions"), 0.0111)), basaltSounds.additions)
        assertEquals(AmbientMood(minecraft("ambient.basalt_deltas.mood"), 6000, 8, 2.0), basaltSounds.mood)

        val split = EnvironmentInput(overworld, overworld.identifier, true, { x, _, _ -> if (x >= 0) pale else emptyMap() }, pale.keys, 6000)
        assertEquals(0.0f, Environment.evaluate(A.MUSIC_VOLUME, split, Vec3d(0.1, 64.0, 0.1)))
        assertEquals(1.0f, Environment.evaluate(A.MUSIC_VOLUME, split, Vec3d(-0.1, 64.0, 0.1)))
    }

    @Test
    fun `parses ambient attribute modifiers from map data`() {
        val parsed = AttributeModifier.parseMap(
            mapOf(
                "minecraft:visual/ambient_particles" to listOf(mapOf("particle" to mapOf("type" to "minecraft:crimson_spore"), "probability" to 0.025)),
                "minecraft:audio/background_music" to emptyMap<String, Any>(),
                "minecraft:audio/music_volume" to 0.0,
                "minecraft:audio/ambient_sounds" to mapOf(
                    "loop" to "minecraft:ambient.nether_wastes.loop",
                    "mood" to mapOf("sound" to "minecraft:ambient.nether_wastes.mood", "tick_delay" to 6000, "block_search_extent" to 8, "offset" to 2.0),
                    "additions" to mapOf("sound" to "minecraft:ambient.nether_wastes.additions", "tick_chance" to 0.0111),
                ),
                "minecraft:audio/firefly_bush_sounds" to mapOf("modifier" to "or", "argument" to true),
            )
        )
        assertEquals(listOf(AmbientParticleEntry(minecraft("crimson_spore"), 0.025f)), parsed[A.AMBIENT_PARTICLES]?.apply(emptyList<AmbientParticleEntry>()))
        assertEquals(BackgroundMusic.EMPTY, parsed[A.BACKGROUND_MUSIC]?.apply(BackgroundMusic()))
        assertEquals(0.0f, parsed[A.MUSIC_VOLUME]?.apply(1.0f))
        assertEquals(
            AmbientSounds(
                minecraft("ambient.nether_wastes.loop"),
                AmbientMood(minecraft("ambient.nether_wastes.mood"), 6000, 8, 2.0),
                listOf(AmbientAddition(minecraft("ambient.nether_wastes.additions"), 0.0111)),
            ),
            parsed[A.AMBIENT_SOUNDS]?.apply(AmbientSounds.EMPTY),
        )
        assertEquals(true, parsed[A.FIREFLY_BUSH_SOUNDS]?.apply(false))

        val appended = AttributeModifier.parseMap(
            mapOf("minecraft:visual/ambient_particles" to mapOf("modifier" to "append", "argument" to listOf(mapOf("probability" to 0.00625, "particle" to mapOf("type" to "minecraft:ash"))))),
        )
        assertEquals(listOf(AmbientParticleEntry(minecraft("ash"), 0.00625f)), appended[A.AMBIENT_PARTICLES]?.apply(emptyList<AmbientParticleEntry>()))
    }
}
