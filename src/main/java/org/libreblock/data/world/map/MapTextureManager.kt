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

package org.libreblock.data.world.map

import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import java.util.concurrent.ConcurrentHashMap

class MapTextureEntry(val id: Int) {
    val textureId: ResourceLocation = ResourceLocation(Namespaces.DEFAULT, "map/$id")
    @Volatile
    var record: MapRecord? = null
    @Volatile
    var dirty: Boolean = true
    @Volatile
    var handle: Any? = null
}

interface MapTextureBackend {
    fun upload(entry: MapTextureEntry, record: MapRecord)
    fun freeAll()
}

class MapTextureManager {
    private val entries = ConcurrentHashMap<Int, MapTextureEntry>()
    @Volatile
    var backend: MapTextureBackend? = null

    operator fun get(id: Int): MapTextureEntry? = entries[id]

    fun getOrCreate(id: Int): MapTextureEntry = entries.computeIfAbsent(id) { MapTextureEntry(it) }

    fun flag(id: Int): MapTextureEntry {
        val entry = getOrCreate(id)
        entry.dirty = true
        return entry
    }

    fun extract(id: Int, record: MapRecord): MapTextureEntry {
        val entry = getOrCreate(id)
        synchronized(entry) {
            if (entry.record !== record) {
                entry.record = record
                entry.dirty = true
            }
            if (entry.dirty) {
                backend?.upload(entry, record)
                entry.dirty = false
            }
        }
        return entry
    }

    fun freeAll() {
        entries.clear()
        backend?.freeAll()
    }
}
