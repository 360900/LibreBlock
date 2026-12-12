/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.input.key

import de.bixilon.kutil.os.OSTypes
import org.libreblock.config.key.KeyCodes

object GlobalHotkeyGuard {
    const val KEYBIND_GRACE_MS = 20L

    fun canTrigger(
        f3Down: Boolean,
        controlsScreenOpen: Boolean,
        lastSelectionMs: Long,
        nowMs: Long,
        isMouse: Boolean = false,
        overlayOpen: Boolean = false,
    ): Boolean {
        if (f3Down) return false
        if (isMouse && overlayOpen) return false
        if (!isMouse && controlsScreenOpen && lastSelectionMs > nowMs - KEYBIND_GRACE_MS) return false
        return true
    }

    fun isMouseKey(code: KeyCodes): Boolean = code.name.startsWith("MOUSE_")

    fun isQuitShortcutHeld(os: OSTypes, isKeyDown: (KeyCodes) -> Boolean): Boolean = when (os) {
        OSTypes.MAC -> (isKeyDown(KeyCodes.KEY_LEFT_SUPER) || isKeyDown(KeyCodes.KEY_RIGHT_SUPER)) && isKeyDown(KeyCodes.KEY_Q)
        else -> (isKeyDown(KeyCodes.KEY_LEFT_ALT) || isKeyDown(KeyCodes.KEY_RIGHT_ALT)) && isKeyDown(KeyCodes.KEY_F4)
    }
}
