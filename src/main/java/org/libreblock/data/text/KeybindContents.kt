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

/** Keybind contents: a known key mapping name shows its binding's key name, else the name as a translation key. */
object KeybindContents {
    /** The display name of the key bound to a key mapping name, null for unknown names; set by the renderer. */
    @Volatile
    var resolver: (String) -> String? = { null }

    /** A supplier that queries the current binding of [name] on every call. */
    fun lookup(name: String): () -> String? = { resolver(name) }
}
