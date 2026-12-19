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

package org.libreblock.tags

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem

class Tag<T : RegistryItem>(
    val values: Collection<T> = emptyList(),
) : Iterable<T> {
    private val entries = values as? Set<T> ?: values.toSet()

    /** Identifiers of the entries, for lookups by identifier alone. */
    val identifiers: Set<ResourceLocation> by lazy(LazyThreadSafetyMode.PUBLICATION) { values.mapTo(HashSet()) { it.identifier } }

    operator fun contains(value: T): Boolean {
        return value in entries
    }

    override fun iterator(): Iterator<T> {
        return values.iterator()
    }
}
