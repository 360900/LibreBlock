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

package org.libreblock.data.text

import org.libreblock.data.language.translate.Translator
import org.libreblock.util.KUtil.toResourceLocation

/** Keybind contents (rendering/text statement 41): a known key mapping name shows its binding's key name, else the name as a translation key. */
object KeybindContents {
    /** The display name of the key bound to a key mapping name, null for unknown names; set by the renderer. */
    @Volatile
    var resolver: (String) -> String? = { null }

    /** A background translation must not consult the renderer, even for a key that was unbound at capture. */
    internal class Snapshot(language: Translator, val names: Map<String, String?>) : Translator by language

    fun display(name: String, translator: Translator?): String {
        val binding = if (translator is Snapshot) translator.names[name] else resolver(name)
        return binding ?: translator?.template(name.toResourceLocation()) ?: name
    }
}
