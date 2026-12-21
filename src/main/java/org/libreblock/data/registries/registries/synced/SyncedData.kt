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

package org.libreblock.data.registries.registries.synced

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.protocol.protocol.buffers.codec.Codecs

/** Looks up decoded synchronized registry entries from holders (numeric id, `id or inline` value, identifier or inline compound). */
object SyncedData {
    private val BANNER_PATTERN = minecraft("banner_pattern")
    private val POT_PATTERN = minecraft("decorated_pot_pattern")
    const val PROVIDES_POT_PATTERN = "minecraft:provides_pottery_pattern"

    fun entry(registries: Registries, registry: ResourceLocation, holder: Any?): Map<*, *>? = when (holder) {
        null -> null
        is Codecs.IdOr<*> -> if (holder.id >= 0) entry(registries, registry, holder.id) else holder.value as? Map<*, *>
        is Map<*, *> -> holder
        is Int -> registries.syncedRegistry(registry)?.getOrNull(holder)?.let { identifier(it) }?.let { entry(registries, registry, it) }
        else -> registries.syncedData[registry]?.get(ResourceLocation.of(holder.toString())) as? Map<*, *>
    }

    /** The entry name a holder refers to, null for an inline value. */
    fun identifier(registries: Registries, registry: ResourceLocation, holder: Any?): ResourceLocation? = when (holder) {
        null, is Map<*, *> -> null
        is Codecs.IdOr<*> -> if (holder.id >= 0) identifier(registries, registry, holder.id) else null
        is Int -> registries.syncedRegistry(registry)?.getOrNull(holder)?.let { identifier(it) }
        else -> ResourceLocation.of(holder.toString())
    }

    /** Banners and shields use the pattern's asset id, falling back to its name for an entry without data. */
    fun bannerPatternAsset(registries: Registries?, holder: Any?): String? {
        if (registries == null) {
            val raw = (holder as? Codecs.IdOr<*>)?.value ?: holder
            return if (raw is Map<*, *>) raw["asset_id"]?.toString() else raw as? String
        }
        return entry(registries, BANNER_PATTERN, holder)?.get("asset_id")?.toString()
            ?: identifier(registries, BANNER_PATTERN, holder)?.toString()
    }

    /** The asset id of the pottery pattern [stack] provides, null without one or for an entry without data. */
    fun potPatternAsset(registries: Registries, stack: ItemStack) =
        entry(registries, POT_PATTERN, ItemData[stack, PROVIDES_POT_PATTERN])?.get("asset_id")?.toString()

    /** A sound event holder: a registry id, an identifier or an inline `{sound_id, range?}`. */
    fun sound(registries: Registries, value: Any?): ResourceLocation? = when (value) {
        null -> null
        is Codecs.IdOr<*> -> if (value.id >= 0) registries.soundEvent.getOrNull(value.id) else sound(registries, value.value)
        is Map<*, *> -> (value["sound_id"] as? String ?: value["sound_name"] as? String)?.let { ResourceLocation.of(SoundEvents.identifier(it)) }
        is String -> ResourceLocation.of(SoundEvents.identifier(value))
        else -> null
    }

    private fun identifier(value: Any) = when (value) {
        is ResourceLocation -> value
        is Identified -> value.identifier
        else -> null
    }
}
