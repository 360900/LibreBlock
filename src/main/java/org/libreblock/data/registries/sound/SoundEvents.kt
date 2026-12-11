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

package org.libreblock.data.registries.sound

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.util.nbt.ItemNbt

/** Sound event holders (spec `data/sound-events`, section 2): an entry of `minecraft:sound_event` by id, or an inline event of `sound_name` and `fixed_range`. */
object SoundEvents {

    /** The data form (NBT, JSON): an identifier of [registry], or `{sound_id, range}`, whose range is absent unless it is a number. */
    fun of(data: Any?, registry: AbstractRegistry<ResourceLocation>): Codecs.IdOr<Map<String, Any?>> = when (data) {
        is String -> registry.getId(ResourceLocation.of(data)).let { require(it >= 0) { "Unknown sound event $data" }; Codecs.IdOr(it, null) }
        is Map<*, *> -> {
            val name = data["sound_id"] as? String ?: throw IllegalArgumentException("Sound event without sound_id")
            Codecs.IdOr(-1, linkedMapOf("sound_name" to ResourceLocation.of(name).toString(), "fixed_range" to ItemNbt.normalize((data["range"] as? Number)?.toFloat())))
        }

        else -> throw IllegalArgumentException("Not a sound event: $data")
    }
}
