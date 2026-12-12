/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.system.window

import org.libreblock.config.key.KeyCodes
import java.util.concurrent.ConcurrentHashMap

/** Keeps the layout names handed out and finds layout changes on platforms that report none, by reading those names again (ui/controls statement 78). */
class KeymapWatcher(private val name: (KeyCodes) -> String?) {
    private val names = ConcurrentHashMap<KeyCodes, String>()
    private val asked: MutableSet<KeyCodes> = ConcurrentHashMap.newKeySet()

    /** Counts the layout changes found by [poll] */
    @Volatile
    var revision = 0
        private set

    /** The name last read for [code], for threads that may not ask the platform */
    fun last(code: KeyCodes): String? {
        asked += code
        return names[code]
    }

    fun read(code: KeyCodes): String? {
        asked += code
        val name = name(code)
        if (name == null) names -= code else names[code] = name
        return name
    }

    /** Reads every name handed out again; a changed one starts a new [revision]. */
    fun poll(): Boolean {
        var changed = false
        for (code in asked) {
            val last = names[code]
            if (read(code) != last) changed = true
        }
        if (changed) revision++
        return changed
    }
}
