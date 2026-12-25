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
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.world.time.MoonPhases
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.abs

/** Value type of an environment attribute: parsing, interpolation and range (rendering/sky, rules 2 and 4). */
sealed class AttributeKind<T : Any>(val interpolates: Boolean) {
    abstract fun parse(value: Any?): T?
    open fun lerp(t: Float, from: T, to: T): T = if (t >= 1.0f) to else from
    open fun clamp(value: T): T = value

    open fun valid(value: Any?): Boolean = true

    class FloatKind(val min: Float = Float.NEGATIVE_INFINITY, val max: Float = Float.POSITIVE_INFINITY) : AttributeKind<Float>(true) {
        override fun parse(value: Any?) = (value as? Number)?.toFloat()
        override fun valid(value: Any?) = value is Float && value.compareTo(min) >= 0 && value.compareTo(max) <= 0
        override fun lerp(t: Float, from: Float, to: Float) = from + t * (to - from)
        override fun clamp(value: Float) = value.coerceIn(min, max)
    }

    object Angle : AttributeKind<Float>(true) {
        override fun parse(value: Any?) = (value as? Number)?.toFloat()
        override fun lerp(t: Float, from: Float, to: Float) = from + t * (to - from)

        /** Partial tick interpolation with degree wrapping; 90 degrees or more jump to the current sample. */
        fun wrapped(t: Float, from: Float, to: Float): Float {
            val difference = wrapDegrees(to - from)
            if (abs(difference) >= 90.0f) return to
            return from + t * difference
        }

        fun wrapDegrees(value: Float): Float {
            var wrapped = value % 360.0f
            if (wrapped >= 180.0f) wrapped -= 360.0f
            if (wrapped < -180.0f) wrapped += 360.0f
            return wrapped
        }
    }

    class ColorKind(val alpha: Boolean) : AttributeKind<EnvColor>(true) {
        override fun parse(value: Any?): EnvColor? {
            val int = when (value) {
                null -> return null
                is Number -> value.toLong().toInt()
                is String -> value.removePrefix("#").toLongOrNull(16)?.toInt() ?: return null
                is List<*> -> {
                    if (value.size !in 3..4 || value.any { it !is Number }) return null
                    val channels = value.map { (it as Number).toFloat() }
                    return EnvColor(channels[0], channels[1], channels[2], channels.getOrElse(3) { 1.0f })
                }
                else -> return null
            }
            if (!alpha) return EnvColor.rgb(int)
            if (value is String && value.removePrefix("#").length <= 6) return EnvColor.rgb(int)
            return EnvColor.argb(int)
        }

        override fun lerp(t: Float, from: EnvColor, to: EnvColor) = from.lerp(t, to)
    }

    object Bool : AttributeKind<Boolean>(false) {
        override fun parse(value: Any?) = when (value) {
            is Boolean -> value
            is Number -> value.toDouble() != 0.0
            else -> null
        }
    }

    object Text : AttributeKind<String>(false) {
        override fun parse(value: Any?) = value as? String
    }

    object BedRules : AttributeKind<BedRule>(false) {
        /** No client code reads the rule, so one that does not decode is replaced by the default. */
        override fun parse(value: Any?): BedRule? {
            if (value !is String && value !is Map<*, *>) return null
            return BedRule.parse(value) ?: BedRule.BED.also { if (!SyncedSchemas.probing) Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Unreadable bed rule: $value" } }
        }
    }

    object Ambient : AttributeKind<AmbientSounds>(false) {
        override fun parse(value: Any?) = AmbientSounds.parse(value)
    }

    object MoonPhase : AttributeKind<MoonPhases>(false) {
        override fun parse(value: Any?) = value?.toString()?.removePrefix("minecraft:")?.let { name ->
            MoonPhases.entries.firstOrNull { it.name.equals(name, true) } ?: if (name == "third_quarter") MoonPhases.LAST_QUARTER else null
        }
    }

    object Particle : AttributeKind<ConfiguredParticle>(false) {
        override fun parse(value: Any?) = AmbientAttributeParser.particle(value)
    }

    object AmbientParticles : AttributeKind<List<AmbientParticleEntry>>(false) {
        override fun parse(value: Any?) = AmbientAttributeParser.ambientParticles(value)
    }

    object BackgroundMusicKind : AttributeKind<BackgroundMusic>(false) {
        override fun parse(value: Any?) = AmbientAttributeParser.backgroundMusic(value)
    }
}

class EnvironmentAttribute<T : Any>(
    val identifier: ResourceLocation,
    val kind: AttributeKind<T>,
    val default: T,
    val positional: Boolean = true,
    val spatial: Boolean = true,
    val syncable: Boolean = true,
) {
    override fun toString() = identifier.toString()
}

object EnvironmentAttributes {
    private val all = mutableListOf<EnvironmentAttribute<*>>()
    private fun <T : Any> register(path: String, kind: AttributeKind<T>, default: T, positional: Boolean = true, spatial: Boolean = true, syncable: Boolean = true) =
        EnvironmentAttribute(minecraft(path), kind, default, positional, spatial, syncable).also { all += it }

    private val RGB = AttributeKind.ColorKind(false)
    private val ARGB = AttributeKind.ColorKind(true)
    private val ANY = AttributeKind.FloatKind()
    private val POSITIVE = AttributeKind.FloatKind(min = 0.0f)

    val FOG_COLOR = register("visual/fog_color", RGB, EnvColor.BLACK)
    val FOG_START = register("visual/fog_start_distance", ANY, 0.0f)
    val FOG_END = register("visual/fog_end_distance", POSITIVE, 1024.0f)
    val SKY_FOG_END = register("visual/sky_fog_end_distance", POSITIVE, 512.0f)
    val CLOUD_FOG_END = register("visual/cloud_fog_end_distance", POSITIVE, 2048.0f)
    val WATER_FOG_COLOR = register("visual/water_fog_color", RGB, EnvColor.rgb(0x050533))
    val WATER_FOG_START = register("visual/water_fog_start_distance", ANY, -8.0f)
    val WATER_FOG_END = register("visual/water_fog_end_distance", POSITIVE, 96.0f)
    val SKY_COLOR = register("visual/sky_color", RGB, EnvColor.BLACK)
    val SUNRISE_SUNSET_COLOR = register("visual/sunrise_sunset_color", ARGB, EnvColor.TRANSPARENT)
    val CLOUD_COLOR = register("visual/cloud_color", ARGB, EnvColor.TRANSPARENT)
    val CLOUD_HEIGHT = register("visual/cloud_height", ANY, 192.33f)
    val SUN_ANGLE = register("visual/sun_angle", AttributeKind.Angle, 0.0f)
    val MOON_ANGLE = register("visual/moon_angle", AttributeKind.Angle, 0.0f)
    val STAR_ANGLE = register("visual/star_angle", AttributeKind.Angle, 0.0f)
    val MOON_PHASE = register("visual/moon_phase", AttributeKind.MoonPhase, MoonPhases.FULL_MOON)
    val STAR_BRIGHTNESS = register("visual/star_brightness", AttributeKind.FloatKind(0.0f, 1.0f), 0.0f)
    val HAS_SKY_OCCLUDER = register("visual/has_sky_occluder", AttributeKind.Bool, false)
    val BLOCK_LIGHT_TINT = register("visual/block_light_tint", RGB, EnvColor.rgb(0xffd88c))
    val SKY_LIGHT_COLOR = register("visual/sky_light_color", RGB, EnvColor.WHITE)
    val SKY_LIGHT_FACTOR = register("visual/sky_light_factor", AttributeKind.FloatKind(0.0f, 1.0f), 1.0f)
    val NIGHT_VISION_COLOR = register("visual/night_vision_color", RGB, EnvColor.rgb(0x999999))
    val AMBIENT_LIGHT_COLOR = register("visual/ambient_light_color", RGB, EnvColor.BLACK)
    val SKY_LIGHT_LEVEL = register("gameplay/sky_light_level", AttributeKind.FloatKind(0.0f, 15.0f), 15.0f, positional = false)
    val AMBIENT_SOUNDS = register("audio/ambient_sounds", AttributeKind.Ambient, AmbientSounds.NONE, positional = true, spatial = false)
    val AMBIENT_PARTICLES = register("visual/ambient_particles", AttributeKind.AmbientParticles, emptyList(), positional = true, spatial = false)
    val DEFAULT_DRIPSTONE_PARTICLE = register("visual/default_dripstone_particle", AttributeKind.Particle, ConfiguredParticle(minecraft("dripping_dripstone_water")), positional = true, spatial = false)
    val BACKGROUND_MUSIC = register("audio/background_music", AttributeKind.BackgroundMusicKind, BackgroundMusic.EMPTY, positional = true, spatial = false)
    val MUSIC_VOLUME = register("audio/music_volume", AttributeKind.FloatKind(0.0f, 1.0f), 1.0f, positional = true, spatial = false)
    val FIREFLY_BUSH_SOUNDS = register("audio/firefly_bush_sounds", AttributeKind.Bool, false, positional = true, spatial = false)
    val CREAKING_ACTIVE = register("gameplay/creaking_active", AttributeKind.Bool, false, positional = true, spatial = false)
    val WATER_EVAPORATES = register("gameplay/water_evaporates", AttributeKind.Bool, false, positional = true, spatial = false)
    val FAST_LAVA = register("gameplay/fast_lava", AttributeKind.Bool, false, positional = false)
    val PIGLINS_ZOMBIFY = register("gameplay/piglins_zombify", AttributeKind.Bool, true, positional = true, spatial = false)

    val BEES_STAY_IN_HIVE = register("gameplay/bees_stay_in_hive", AttributeKind.Bool, false, positional = false, syncable = false)
    val BED_RULE = register("gameplay/bed_rule", AttributeKind.BedRules, BedRule.BED, positional = false, syncable = false)
    val STRAW_BED_RULE = register("gameplay/straw_bed_rule", AttributeKind.BedRules, BedRule.STRAW_BED, positional = false, syncable = false)
    val RESPAWN_ANCHOR_WORKS = register("gameplay/respawn_anchor_works", AttributeKind.Bool, false, positional = false, syncable = false)
    val NETHER_PORTAL_SPAWNS_PIGLIN = register("gameplay/nether_portal_spawns_piglin", AttributeKind.Bool, false, positional = false, syncable = false)
    val CAN_START_RAID = register("gameplay/can_start_raid", AttributeKind.Bool, true, positional = false, syncable = false)
    val SNOW_GOLEM_MELTS = register("gameplay/snow_golem_melts", AttributeKind.Bool, false, positional = false, syncable = false)
    val NATURAL_MOB_SPAWNS = register("gameplay/natural_mob_spawns", AttributeKind.Bool, true, positional = false, syncable = false)
    val CREATURE_WORLD_GEN_SPAWN_PROBABILITY = register("gameplay/creature_world_gen_spawn_probability", AttributeKind.FloatKind(0.0f, 1.0f), 0.0f, positional = false, syncable = false)
    val INCREASED_FIRE_BURNOUT = register("gameplay/increased_fire_burnout", AttributeKind.Bool, false, positional = false, syncable = false)
    val CAN_PILLAGER_PATROL_SPAWN = register("gameplay/can_pillager_patrol_spawn", AttributeKind.Bool, true, positional = false, syncable = false)
    val CAT_WAKING_UP_GIFT_CHANCE = register("gameplay/cat_waking_up_gift_chance", AttributeKind.FloatKind(0.0f, 1.0f), 0.0f, positional = false, syncable = false)
    val EYEBLOSSOM_OPEN = register("gameplay/eyeblossom_open", AttributeKind.Bool, false, positional = false, syncable = false)
    val MONSTERS_BURN = register("gameplay/monsters_burn", AttributeKind.Bool, false, positional = false, syncable = false)
    val TURTLE_EGG_HATCH_CHANCE = register("gameplay/turtle_egg_hatch_chance", AttributeKind.FloatKind(0.0f, 1.0f), 0.0f, positional = false, syncable = false)
    val SURFACE_SLIME_SPAWN_CHANCE = register("gameplay/surface_slime_spawn_chance", AttributeKind.FloatKind(0.0f, 1.0f), 0.0f, positional = false, syncable = false)
    val VILLAGER_ACTIVITY = register("gameplay/villager_activity", AttributeKind.Text, "", positional = false, syncable = false)
    val BABY_VILLAGER_ACTIVITY = register("gameplay/baby_villager_activity", AttributeKind.Text, "", positional = false, syncable = false)

    val ATTRIBUTES: List<EnvironmentAttribute<*>> = all

    operator fun get(identifier: ResourceLocation) = ATTRIBUTES.firstOrNull { it.identifier == identifier }
}
