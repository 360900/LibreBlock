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

package org.libreblock.config.profile.profiles.gui.chat

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum

/** Narrator option values 0 to 3 (spec ui/chat statement 42). */
enum class NarratorModes {
    OFF,
    ALL,
    CHAT,
    SYSTEM,
    ;

    val chat get() = this == ALL || this == CHAT
    val system get() = this == ALL || this == SYSTEM
    val key get() = "options.narrator.${name.lowercase()}"

    fun next() = byId(ordinal + 1)
    fun previous() = byId(ordinal - 1)

    companion object : ValuesEnum<NarratorModes> {
        override val VALUES: Array<NarratorModes> = values()
        override val NAME_MAP: Map<String, NarratorModes> = EnumUtil.getEnumValues(VALUES)

        fun byId(id: Int) = VALUES[Math.floorMod(id, VALUES.size)]
    }
}
