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

import org.libreblock.data.registries.identified.ResourceLocation
import java.util.*

/** A sound event: its subtitle and weighted elements in definition order (sound/engine 1.2, 1.5 and 2.1). */
class SoundType(
    val identifier: ResourceLocation,
    val subtitle: ResourceLocation?,
    val sounds: MutableList<Sound> = mutableListOf(),
) {

    fun weight(element: Sound, lookup: (ResourceLocation) -> SoundType?): Int = if (element.event) lookup(element.name)?.totalWeight(lookup) ?: 0 else element.weight

    fun totalWeight(lookup: (ResourceLocation) -> SoundType?): Int {
        var total = 0
        for (sound in sounds) total += weight(sound, lookup)
        return total
    }

    fun select(random: Random, lookup: (ResourceLocation) -> SoundType?): ResolvedSound? {
        val total = totalWeight(lookup)
        if (sounds.isEmpty() || total == 0) return null
        var left = random.nextInt(total)
        for (sound in sounds) {
            left -= weight(sound, lookup)
            if (left >= 0) continue
            if (!sound.event) return sound.resolve(identifier)
            val resolved = lookup(sound.name)?.select(random, lookup) ?: return null
            return resolved.copy(event = identifier, volume = resolved.volume * sound.volume, pitch = resolved.pitch * sound.pitch, stream = resolved.stream || sound.stream)
        }
        return null
    }
}
