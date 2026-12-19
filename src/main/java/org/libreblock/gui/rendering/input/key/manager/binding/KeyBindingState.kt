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

package org.libreblock.gui.rendering.input.key.manager.binding

import de.bixilon.kutil.time.TimeUtil
import org.libreblock.config.key.KeyBinding

data class KeyBindingState(
    var binding: KeyBinding,
    val default: KeyBinding = binding,
    val pressed: Boolean = false,
    val callback: MutableSet<KeyBindingCallback> = mutableSetOf(),
) {
    var lastChange = TimeUtil.NULL

    /** Presses not yet taken by a per-tick action (ui/controls statements 6 and 7). */
    var presses = 0

    var debugAction: () -> Boolean = { true }
}
