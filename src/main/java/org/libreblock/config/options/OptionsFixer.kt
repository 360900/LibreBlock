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

package org.libreblock.config.options

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Upgrades raw `options.txt` entries from older data versions (spec other/gaps-9 statements 13.1 and 15). */
object OptionsFixer {
    const val LEGACY_GRAPHICS = "graphicsMode"
    const val LEGACY_MUSIC_TOAST = "showNowPlayingToast"
    const val LEGACY_SOCIAL_KEY = "key_key.socialInteractions"
    const val BLURRINESS = "menuBackgroundBlurriness"

    fun version(raw: Map<String, String>) = raw[GameOptions.VERSION]?.toIntOrNull() ?: 0

    fun upgrade(raw: MutableMap<String, String>, version: Int) {
        if (version > GameOptions.DATA_VERSION) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Options are from a newer version ($version), reading them without upgrade" }
            return
        }
        if (version < 3943) raw[BLURRINESS]?.let { raw[BLURRINESS] = blurriness(it) }
        if (version < 4651) splitGraphics(raw)
        if (version < 4661) raw.remove(LEGACY_MUSIC_TOAST)?.let { raw["musicToast"] = if (it == "false") "\"never\"" else "\"pause_and_toast\"" }
        if (version < 5117) raw["preferredGraphicsBackend"] = "\"default\""
        if (version < 5121) raw.remove(LEGACY_SOCIAL_KEY)?.let { raw["key_key.otherPlayers"] = it }
    }

    /** Step 3943: the old 0 to 1 blurriness scaled to 0 to 10, half up in single precision; not a number gives 5. */
    fun blurriness(value: String): String {
        val number = value.trim().toFloatOrNull() ?: return "5"
        return Math.round(number * 10.0f).toString()
    }

    private fun splitGraphics(raw: MutableMap<String, String>) {
        val mode = raw[LEGACY_GRAPHICS]
        val fast = mode == "0"
        val fabulous = mode == "2"
        raw["graphicsPreset"] = "\"${GameOptions.CUSTOM}\""
        raw["cutoutLeaves"] = (!fast).toString()
        raw["weatherRadius"] = if (fast) "5" else "10"
        raw["vignette"] = (!fast).toString()
        raw["improvedTransparency"] = fabulous.toString()
    }
}
