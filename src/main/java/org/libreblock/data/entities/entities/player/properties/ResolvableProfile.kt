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

package org.libreblock.data.entities.entities.player.properties

import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.ResourceLocation
import java.util.*

/** A resolvable profile (mannequin metadata, player heads) with its skin patch. */
data class ResolvableProfile(
    val uuid: UUID?,
    val name: String?,
    val properties: List<Map<String, Any?>>,
    val patch: SkinPatch = SkinPatch.EMPTY,
    /** A partial profile with no properties and exactly one of name or uuid, resolved before use. */
    val dynamic: Boolean = false,
) {

    /** The profile id, else the offline id of its name, else the nil id. */
    val id: UUID get() = uuid ?: name?.let { offline(it) } ?: NIL

    val textures: PlayerTextures?
        get() {
            val property = properties.firstOrNull { it["name"] == PlayerProperties.TEXTURE_PROPERTIES } ?: return null
            return runCatching { PlayerTextures.of(property["value"].toString(), property["signature"]?.toString()) }.getOrNull()
        }

    data class SkinPatch(
        val body: ResourceLocation? = null,
        val cape: ResourceLocation? = null,
        val elytra: ResourceLocation? = null,
        val model: SkinModel? = null,
    ) {
        val empty: Boolean get() = body == null && cape == null && elytra == null && model == null

        companion object {
            val EMPTY = SkinPatch()

            /** `namespace:path` to the resource texture `namespace:textures/<path>.png`. */
            fun texture(id: ResourceLocation) = ResourceLocation(id.namespace, "textures/${id.path}.png")
        }
    }

    companion object {
        val NIL = UUID(0L, 0L)

        /** At most 16 UTF-16 units, each from 33 to 126 (other/gaps-6 statement 13). */
        fun validName(name: String) = name.length <= 16 && name.all { it.code in 33..126 }

        fun offline(name: String): UUID = UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray(Charsets.UTF_8))

        /**
         * The properties of a profile's data form, regrouped as the game stores them; entries that are not a property are skipped.
         * A property list keeps names in first-appearance order and each name's values in list order.
         * A property map (name to value strings, no signatures) gives one property per value, names in the received map's hash-map bucket order.
         */
        fun properties(raw: Any?): List<Map<String, Any?>> = when (raw) {
            is List<*> -> raw.mapNotNull { entry ->
                val property = entry as? Map<*, *> ?: return@mapNotNull null
                val name = property["name"] as? String ?: return@mapNotNull null
                val value = property["value"] as? String ?: return@mapNotNull null
                linkedMapOf<String, Any?>("name" to name, "value" to value).apply { (property["signature"] as? String)?.let { this["signature"] = it } }
            }.groupBy { it["name"] }.values.flatten()
            is Map<*, *> -> {
                val names = raw.entries.mapNotNull { (name, values) -> if (name is String && values is List<*>) name to values.filterIsInstance<String>() else null }
                var buckets = 16
                while (names.size > buckets / 4 * 3) buckets *= 2
                fun bucket(name: String) = name.hashCode().let { (buckets - 1) and (it xor (it ushr 16)) }
                names.withIndex().sortedWith(compareBy({ bucket(it.value.first) }, { it.index })).flatMap { (_, entry) -> entry.second.map { linkedMapOf<String, Any?>("name" to entry.first, "value" to it) } }
            }
            else -> emptyList()
        }

        /** Reads the mannequin profile metadata map (see ResolvableProfileEntityDataType). */
        fun of(data: Map<String, Any?>): ResolvableProfile {
            val full = data["profile_kind"] == 1
            val profile = if (full) data["profile"] as Map<*, *> else data
            val patch = SkinPatch(
                body = data["body"] as? ResourceLocation,
                cape = data["cape"] as? ResourceLocation,
                elytra = data["elytra"] as? ResourceLocation,
                model = (data["model"] as? Boolean)?.let { if (it) SkinModel.SLIM else SkinModel.WIDE },
            )
            val uuid = profile["uuid"] as? UUID
            val name = profile["username"] as? String
            @Suppress("UNCHECKED_CAST")
            val properties = profile["properties"] as? List<Map<String, Any?>> ?: emptyList()
            return ResolvableProfile(uuid, name, properties, patch, !full && properties.isEmpty() && (uuid == null) != (name == null))
        }
    }
}
