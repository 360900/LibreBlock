/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.sound.sounds

import de.bixilon.kutil.json.JsonUtil.asJsonList
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.KUtil.toResourceLocation
import java.util.*

data class SoundType(
    val soundEvent: ResourceLocation,
    val sounds: List<Sound>,
    val subtitle: ResourceLocation?,
) {
    val totalWeight: Int

    init {
        var totalWeight = 0
        for (sound in sounds) {
            totalWeight += sound.weight
        }

        this.totalWeight = totalWeight
    }

    fun getSound(random: Random): Sound? {
        if (sounds.isEmpty() || totalWeight <= 0) {
            return null
        }
        var weightLeft = Math.floorMod(random.nextLong(), totalWeight.toLong()).toInt()

        for (sound in sounds) {
            weightLeft -= sound.weight
            if (weightLeft < 0) {
                return sound
            }
        }

        throw IllegalStateException("Could not find sound: This should never happen!")
    }

    companion object {
        private const val MAX_DEPTH = 16

        operator fun invoke(soundEvent: ResourceLocation, data: Map<String, Any>): SoundType {
            // ToDo: "replace" attribute
            val subtitle = data["subtitle"]?.toResourceLocation()
            val sounds: MutableList<Sound> = mutableListOf()

            for (soundData in data["sounds"].asJsonList()) {
                sounds += Sound(soundEvent, soundData ?: continue)
            }
            return SoundType(
                soundEvent = soundEvent,
                sounds = sounds,
                subtitle = subtitle,
            )
        }

        /** Follows event references, combining the volume and pitch multipliers along the way. */
        fun resolve(event: ResourceLocation, lookup: (ResourceLocation) -> SoundType?, random: Random, depth: Int = 0): Sound? {
            if (depth > MAX_DEPTH) return null
            val sound = lookup(event)?.getSound(random) ?: return null
            val nested = sound.event ?: return sound

            val resolved = resolve(nested, lookup, random, depth + 1) ?: return null
            return resolved.copy(
                soundEvent = event,
                volume = sound.volume * resolved.volume,
                pitch = sound.pitch * resolved.pitch,
            )
        }
    }
}
