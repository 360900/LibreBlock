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
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.util.nbt.ItemNbt

/** Sound event holders (spec `data/sound-events`, section 2): an entry of `minecraft:sound_event` by id, or an inline event of `sound_name` and `fixed_range`. */
object SoundEvents {

    /** Decodes an identifier, defaulting the namespace to minecraft and rejecting malformed names. */
    fun identifier(value: Any?): String {
        val text = value as? String ?: throw IllegalArgumentException("Not an identifier: $value")
        val identifier = try {
            ResourceLocationUtil.identifier(text)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid identifier: $text", error)
        }
        require(identifier.path.isNotEmpty()) { "Invalid identifier: $text" }
        return identifier.toString()
    }

    /** The lenient optional float `range` of an inline sound event, null when absent or not a number. */
    fun range(value: Any?): Float? = (value as? Number)?.toFloat()?.let { ItemNbt.normalize(it) as? Float }

    /** The data form (NBT, JSON): an identifier of [registry], or `{sound_id, range}`, whose range is absent unless it is a number. */
    fun of(data: Any?, registry: AbstractRegistry<ResourceLocation>?): Codecs.IdOr<Map<String, Any?>> = when (data) {
        is String -> {
            val name = identifier(data)
            val id = registry?.getId(ResourceLocation.of(name)) ?: -1
            require(id >= 0) { "Unknown sound event $data" }
            Codecs.IdOr(id, null)
        }

        is Map<*, *> -> {
            val name = identifier(data["sound_id"] ?: throw IllegalArgumentException("Sound event without sound_id"))
            Codecs.IdOr(-1, linkedMapOf("sound_name" to name, "fixed_range" to range(data["range"])))
        }

        else -> throw IllegalArgumentException("Not a sound event: $data")
    }
}
