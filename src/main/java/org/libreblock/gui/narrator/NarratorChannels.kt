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

package org.libreblock.gui.narrator

import org.libreblock.config.profile.profiles.gui.chat.NarratorModes

/** Speech channels and the modes they speak in (ui/social-accessibility 2.2). */
enum class NarratorChannels(val interrupt: Boolean, vararg val modes: NarratorModes) {
    CHAT(false, NarratorModes.ALL, NarratorModes.CHAT),
    SYSTEM_CHAT(false, NarratorModes.ALL, NarratorModes.CHAT, NarratorModes.SYSTEM),
    SYSTEM_QUEUED(false, NarratorModes.ALL, NarratorModes.SYSTEM),
    SYSTEM_NOW(true, NarratorModes.ALL, NarratorModes.SYSTEM),
    ;

    fun speaks(mode: NarratorModes) = mode in modes
}
