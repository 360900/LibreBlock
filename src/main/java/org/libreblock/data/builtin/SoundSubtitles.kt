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

package org.libreblock.data.builtin

import de.bixilon.kutil.cast.CastUtil.unsafeCast

/** The subtitle key of every built-in sound event that has one, by event path (spec `data/sound-subtitles`). */
object SoundSubtitles {
    private val KEYS: Map<String, String> by lazy { BuiltinData.read("sound_subtitles") }

    operator fun get(event: String): String? = KEYS[event]

    /** A `minecraft` sounds.json with the built-in key added to every entry that has none. */
    fun fill(file: Map<String, Any?>): Map<String, Any?> = file.mapValuesTo(LinkedHashMap()) { (event, entry) ->
        if (entry !is Map<*, *> || "subtitle" in entry) return@mapValuesTo entry
        val key = this[event] ?: return@mapValuesTo entry
        entry.unsafeCast<Map<String, Any?>>() + ("subtitle" to key)
    }
}
