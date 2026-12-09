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

package org.libreblock.client.server

data class ServerFilter(
    val hideOffline: Boolean = false,
    val hideFull: Boolean = false,
    val hideEmpty: Boolean = false,
) {

    fun hides(offline: Boolean, usedSlots: Int?, slots: Int?): Boolean {
        if (hideOffline && offline) return true
        if (slots == null || slots <= 0) return false
        val used = usedSlots ?: 0
        if (hideFull && used >= slots) return true
        if (hideEmpty && used == 0) return true
        return false
    }
}
