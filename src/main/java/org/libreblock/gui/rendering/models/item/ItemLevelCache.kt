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

package org.libreblock.gui.rendering.models.item

import org.libreblock.data.registries.registries.Registries
import java.util.WeakHashMap

/** Caches a value per client level and registry revision; [ItemLevelView.key] identifies the level. */
internal class ItemLevelCache<T> {
    private class Entry<T>(val revision: Int, val value: T)

    private val entries = WeakHashMap<Any, Entry<T>>()

    fun get(level: ItemLevelView, registries: Registries?, compute: () -> T): T {
        val key = level.key
        val revision = registries?.revision ?: -1
        synchronized(entries) {
            entries[key]?.takeIf { it.revision == revision }?.let { return it.value }
            val value = compute()
            entries[key] = Entry(revision, value)
            return value
        }
    }
}
