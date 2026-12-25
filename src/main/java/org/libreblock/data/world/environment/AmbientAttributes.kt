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

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.ParticleDataFactories
import org.libreblock.data.registries.sound.SoundEvents

/** A particle type with the options it is configured with. */
data class ConfiguredParticle(
    val type: ResourceLocation,
    val options: Map<String, Any?> = emptyMap(),
)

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

internal object AmbientAttributeParser {
    fun soundId(value: Any?): ResourceLocation? = when (value) {
        is ResourceLocation -> value
        is String -> runCatching { ResourceLocation.of(SoundEvents.identifier(value)) }.getOrNull()
        is Map<*, *> -> (value["sound_id"] ?: value["sound_name"] ?: value["id"])?.let { soundId(it) }
        else -> null
    }

    fun particleId(value: Any?): ResourceLocation? = when (value) {
        is ResourceLocation -> value
        is String -> particleId(mapOf("type" to value))
        is Map<*, *> -> (value["type"] as? String)?.let { runCatching { ResourceLocation.of(SoundEvents.identifier(it)) }.getOrNull() }?.takeIf { it !in ParticleDataFactories.BLOCK_TYPES || blockState(value["block_state"]) }
        else -> null
    }

    fun particle(value: Any?): ConfiguredParticle? = when (value) {
        is ConfiguredParticle -> value
        else -> particleId(value)?.let { ConfiguredParticle(it, options(value)) }
    }

    private fun options(value: Any?): Map<String, Any?> = (value as? Map<*, *>)?.entries?.mapNotNull { (k, v) -> k?.toString()?.takeIf { it != "type" }?.let { it to v } }?.toMap() ?: emptyMap()

    private fun blockState(value: Any?) = ((if (value is Map<*, *>) value["id"] else value) as? String)?.let { runCatching { ResourceLocation.of(SoundEvents.identifier(it)) }.isSuccess } == true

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
            val particle = particle(map["particle"]) ?: return null
            val probability = float(map["probability"])?.coerceIn(0.0f, 1.0f) ?: return null
            AmbientParticleEntry(particle.type, probability, particle.options)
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
