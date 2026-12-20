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

    /** Reads [code]'s name now; a name that changed since it was handed out starts a new [revision] (a key event may read it before the next [poll]). */
    fun read(code: KeyCodes): String? {
        val name = load(code)
        if (name.second) revision++
        return name.first
    }

    /** The name of [code] and whether it differs from the one handed out before. */
    private fun load(code: KeyCodes): Pair<String?, Boolean> {
        val known = !asked.add(code)
        val name = name(code)
        val last = if (name == null) names.remove(code) else names.put(code, name)
        return name to (known && last != name)
    }

    /** Reads every name handed out again; a changed one starts a new [revision]. */
    fun poll(): Boolean {
        var changed = false
        for (code in asked) {
            if (load(code).second) changed = true
        }
        if (changed) revision++
        return changed
    }
}
