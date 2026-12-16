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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.data.world.environment.AttributeModifier.Override
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.data.world.environment.EnvironmentAttributes as A

data class AmbientParticleEntry(
    val particle: ResourceLocation,
    val probability: Float,
    val options: Map<String, Any?> = emptyMap(),
)

data class MusicTrack(
    val sound: ResourceLocation,
    val minDelay: Int,
    val maxDelay: Int,
    val replaceCurrentMusic: Boolean = false,
)

data class BackgroundMusic(
    val default: MusicTrack? = null,
    val creative: MusicTrack? = null,
    val underwater: MusicTrack? = null,
) {
    fun select(underwater: Boolean, creative: Boolean): MusicTrack? = when {
        underwater && this.underwater != null -> this.underwater
        creative && this.creative != null -> this.creative
        else -> default
    }

    companion object {
        val EMPTY = BackgroundMusic()
    }
}

/** Shipped 26.4 biome environment attributes (world/ambient, Data and identifiers). */
object ShippedBiomes {
    private val GAME_MUSIC = MusicTrack(minecraft("music.game"), 12000, 24000, false)
    private val CREATIVE_MUSIC = MusicTrack(minecraft("music.creative"), 12000, 24000, false)
    private val UNDERWATER_MUSIC = MusicTrack(minecraft("music.under_water"), 12000, 24000, false)
    private val OCEAN_MUSIC = BackgroundMusic(GAME_MUSIC, CREATIVE_MUSIC, UNDERWATER_MUSIC)

    private fun overworldMusic(name: String) = mapOf<EnvironmentAttribute<*>, AttributeModifier>(
        A.BACKGROUND_MUSIC to Override(BackgroundMusic(default = MusicTrack(minecraft("music.overworld.$name"), 12000, 24000, false))),
    )

    private fun nether(biome: String, particle: Pair<String, Float>? = null): AttributeMap {
        val map = LinkedHashMap<EnvironmentAttribute<*>, AttributeModifier>()
        map[A.AMBIENT_SOUNDS] = Override(
            AmbientSounds(
                loop = minecraft("ambient.$biome.loop"),
                mood = AmbientMood(minecraft("ambient.$biome.mood"), 6000, 8, 2.0),
                additions = listOf(AmbientAddition(minecraft("ambient.$biome.additions"), 0.0111)),
            )
        )
        map[A.BACKGROUND_MUSIC] = Override(BackgroundMusic(default = MusicTrack(minecraft("music.nether.$biome"), 12000, 24000, false)))
        if (particle != null) {
            map[A.AMBIENT_PARTICLES] = Override(listOf(AmbientParticleEntry(minecraft(particle.first), particle.second)))
        }
        return map
    }

    val ATTRIBUTES: Map<ResourceLocation, AttributeMap> = buildMap {
        put(minecraft("nether_wastes"), nether("nether_wastes"))
        put(minecraft("crimson_forest"), nether("crimson_forest", "crimson_spore" to 0.025f))
        put(minecraft("warped_forest"), nether("warped_forest", "warped_spore" to 0.01428f))
        put(minecraft("soul_sand_valley"), nether("soul_sand_valley", "ash" to 0.00625f))
        put(minecraft("basalt_deltas"), nether("basalt_deltas", "white_ash" to 0.118093334f))

        fun putMusic(name: String, vararg biomes: String) {
            val map = overworldMusic(name)
            for (biome in biomes) put(minecraft(biome), map)
        }
        putMusic("badlands", "badlands", "eroded_badlands", "wooded_badlands")
        putMusic("bamboo_jungle", "bamboo_jungle")
        putMusic("forest", "birch_forest", "dappled_forest", "dark_forest", "forest", "old_growth_birch_forest")
        putMusic("cherry_grove", "cherry_grove")
        putMusic("deep_dark", "deep_dark")
        putMusic("desert", "desert")
        putMusic("dripstone_caves", "dripstone_caves")
        putMusic("flower_forest", "flower_forest")
        putMusic("frozen_peaks", "frozen_peaks")
        putMusic("grove", "grove")
        putMusic("sulfur_caves", "ice_caves", "sulfur_caves")
        putMusic("jagged_peaks", "jagged_peaks")
        putMusic("jungle", "jungle")
        putMusic("lush_caves", "lush_caves")
        putMusic("swamp", "swamp", "mangrove_swamp")
        putMusic("meadow", "meadow")
        putMusic("old_growth_taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga")
        putMusic("snowy_slopes", "snowy_slopes")
        putMusic("sparse_jungle", "sparse_jungle")
        putMusic("stony_peaks", "stony_peaks")

        val ocean = mapOf<EnvironmentAttribute<*>, AttributeModifier>(A.BACKGROUND_MUSIC to Override(OCEAN_MUSIC))
        for (biome in listOf("warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean", "river", "frozen_river")) {
            put(minecraft(biome), ocean)
        }

        put(
            minecraft("pale_garden"), mapOf(
                A.BACKGROUND_MUSIC to Override(BackgroundMusic.EMPTY),
                A.MUSIC_VOLUME to Override(0.0f),
            )
        )
    }

    operator fun get(identifier: ResourceLocation): AttributeMap = ATTRIBUTES[identifier] ?: emptyMap()
}

internal object AmbientAttributeParser {
    fun soundId(value: Any?): ResourceLocation? = when (value) {
        is ResourceLocation -> value
        is String -> runCatching { ResourceLocation.of(SoundEvents.identifier(value)) }.getOrNull()
        is Map<*, *> -> (value["sound_id"] ?: value["sound_name"] ?: value["id"])?.let { soundId(it) }
        else -> null
    }

    fun particleId(value: Any?): ResourceLocation? = when (value) {
        is ResourceLocation -> value
        is String -> runCatching { ResourceLocation.of(SoundEvents.identifier(value)) }.getOrNull()
        is Map<*, *> -> (value["type"] as? String)?.let { runCatching { ResourceLocation.of(SoundEvents.identifier(it)) }.getOrNull() }
        else -> null
    }

    fun float(value: Any?): Float? = (value as? Number)?.toFloat()
    fun double(value: Any?): Double? = (value as? Number)?.toDouble()
    fun int(value: Any?): Int? = (value as? Number)?.toInt()
    fun bool(value: Any?): Boolean? = when (value) {
        is Boolean -> value
        is Number -> value.toDouble() != 0.0
        else -> null
    }

    fun ambientParticles(value: Any?): List<AmbientParticleEntry>? {
        val list = value as? List<*> ?: return null
        return list.map { entry ->
            val map = entry as? Map<*, *> ?: return null
            val raw = map["particle"]
            val id = particleId(raw) ?: return null
            val probability = float(map["probability"])?.coerceIn(0.0f, 1.0f) ?: return null
            val options = (raw as? Map<*, *>)?.entries?.mapNotNull { (k, v) -> k?.toString()?.takeIf { it != "type" }?.let { it to v } }?.toMap() ?: emptyMap()
            AmbientParticleEntry(id, probability, options)
        }
    }

    fun musicTrack(value: Any?): MusicTrack? {
        val map = value as? Map<*, *> ?: return null
        val sound = soundId(map["sound"]) ?: return null
        val min = int(map["min_delay"]) ?: return null
        val max = int(map["max_delay"]) ?: return null
        val replace = if ("replace_current_music" in map) bool(map["replace_current_music"]) ?: return null else false
        return MusicTrack(sound, min, max, replace)
    }

    fun backgroundMusic(value: Any?): BackgroundMusic? {
        val map = value as? Map<*, *> ?: return null
        fun track(key: String): MusicTrack? = if (key !in map) null else musicTrack(map[key]) ?: throw IllegalArgumentException("Invalid music track $key")
        return try {
            BackgroundMusic(
                default = track("default"),
                creative = track("creative"),
                underwater = track("underwater"),
            )
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
