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

import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack

/** A data pack the client can read synchronized registry entries from. */
fun interface KnownPackSource {
    /** The entry at `<entry namespace>:<registry path>/<entry path>` in the data form of its registry, or null when the pack has none. */
    fun read(registry: ResourceLocation, entry: ResourceLocation): Any?
}

/** The known packs the client trusts, by their triple (data/synced-registries, 1; data/core-pack-world, Known packs). */
class KnownPackRepository(val packs: Map<KnownPack, KnownPackSource>) {

    /** The offered packs the client trusts, in the server's order. */
    fun select(offered: List<KnownPack>) = offered.filter { it in packs }

    /** Reads an entry listed without data from the last selected pack that has it, null when none has; [reading] is told each pack before it is read. */
    fun find(selected: List<KnownPack>, registry: ResourceLocation, entry: ResourceLocation, reading: (KnownPack) -> Unit = {}): Any? {
        for (pack in selected.asReversed()) return (packs[pack] ?: continue).also { reading(pack) }.read(registry, entry) ?: continue
        return null
    }

    companion object {
        val EMPTY = KnownPackRepository(emptyMap())
        private val NO_ENTRIES = KnownPackSource { _, _ -> null }

        /** The built-in pack, read from [CorePackTable], and the bundled feature packs. */
        val BUILT_IN: KnownPackRepository by lazy {
            val packs = LinkedHashMap<KnownPack, KnownPackSource>()
            packs[CorePackTable.core.pack()] = KnownPackSource(CorePackTable::get)
            for (feature in CorePackTable.features) packs[feature.pack()] = NO_ENTRIES
            KnownPackRepository(packs)
        }

        /** The packs of the release [version]: the tables hold those of [BUILT_IN]'s version only. */
        fun of(version: String) = if (version == CorePackTable.core[2]) BUILT_IN else EMPTY

        private fun List<String>.pack() = KnownPack(this[0], this[1], this[2])
    }
}
