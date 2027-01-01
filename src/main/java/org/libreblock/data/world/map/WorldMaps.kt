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

import java.util.concurrent.ConcurrentHashMap

class WorldMaps {
    private val records = ConcurrentHashMap<Int, MapRecord>()
    val textures = MapTextureManager()

    operator fun get(id: Int): MapRecord? = records[id]

    fun getOrCreate(id: Int, scale: Byte, locked: Boolean): MapRecord {
        return records.computeIfAbsent(id) { MapRecord(id, scale, locked) }
    }

    /** Forgets what map [id] shows. */
    fun blank(id: Int, scale: Byte) {
        records[id] = MapRecord(id, scale, false)
        flag(id)
    }

    fun flag(id: Int) {
        textures.flag(id)
    }

    fun clearRecords() {
        records.clear()
    }

    fun clearAll() {
        records.clear()
        textures.freeAll()
    }
}
