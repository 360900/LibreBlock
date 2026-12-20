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

import org.libreblock.config.key.InputKey

/** Saved key names: `key.keyboard.<suffix>` by scancode value and `key.mouse.<name>` by button number. */
object KeyNames {
    const val KEYBOARD = "key.keyboard"
    const val MOUSE = "key.mouse"
    const val UNKNOWN = "$KEYBOARD.unknown"

    fun keyboard(value: Int) = InputKey.name(InputKey.Types.KEYBOARD, value)
    fun mouse(button: Int) = InputKey.name(InputKey.Types.MOUSE, button)
    fun resolve(text: String) = InputKey.parse(text).name
}
