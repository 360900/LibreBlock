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
package org.libreblock.data.text

/** Piece budget of one component walk: at most [MAX_PIECES] pieces are accepted, later ones are dropped. */
class VisitBudget(private var remaining: Int = MAX_PIECES) {

    fun take(): Boolean {
        if (remaining <= 0) return false
        remaining--
        return true
    }

    companion object {
        const val MAX_PIECES = 65536
        const val MAX_PLAIN_LENGTH = 1048576
    }
}
