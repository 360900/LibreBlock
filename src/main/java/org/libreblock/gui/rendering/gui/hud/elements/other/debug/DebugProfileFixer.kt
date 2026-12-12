/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Upgrades `debug-profile.json` from older data versions (spec other/gaps-9 statements 13.3 and 16). */
object DebugProfileFixer {
    const val DATA_VERSION = "DataVersion"
    const val VERSION = 5136
    const val DEFAULT_VERSION = 4649

    /** Removes the version from [json] and upgrades its `custom` map in place. */
    fun upgrade(json: MutableMap<String, Any?>) {
        val version = (json.remove(DATA_VERSION) as? Number)?.toInt() ?: DEFAULT_VERSION
        if (version > VERSION) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Debug profile is from a newer version ($version), reading it without upgrade" }
            return
        }
        val custom = (json["custom"] as? Map<*, *>)?.entries?.associateTo(LinkedHashMap<String, Any?>()) { it.key.toString() to it.value } ?: return
        if (version < 4650) custom.replaceAll { _, value -> if (value == "inF3") "inOverlay" else value }
        if (version < 4763) {
            rename(custom, "minecraft:looking_at_block", "minecraft:looking_at_block_state", false)
            rename(custom, "minecraft:looking_at_fluid", "minecraft:looking_at_fluid_state", false)
        }
        if (version < 5001) rename(custom, "minecraft:post_effect", "minecraft:post_effects", true)
        json["custom"] = custom
    }

    private fun rename(map: MutableMap<String, Any?>, from: String, to: String, overwrite: Boolean) {
        if (from !in map) return
        val value = map.remove(from)
        if (overwrite || to !in map) map[to] = value
    }
}
