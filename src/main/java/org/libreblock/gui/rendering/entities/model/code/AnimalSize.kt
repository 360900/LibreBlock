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

package org.libreblock.gui.rendering.entities.model.code

import java.util.UUID

/** LibreBlock draws the animals of a herd in slightly different sizes. */
object AnimalSize {
    const val MIN = 0.9f
    const val MAX = 1.1f

    /** The factor of the animal with [uuid], the same for as long as it exists and in every client. */
    fun of(uuid: UUID): Float {
        // mixed, as a server may count its ids up instead of drawing them
        var bits = uuid.mostSignificantBits * 31 + uuid.leastSignificantBits
        bits = (bits xor (bits ushr 30)) * -0x40a7b892e31b1a47L
        bits = (bits xor (bits ushr 27)) * -0x6b2fb644ecceee15L
        bits = bits xor (bits ushr 31)
        return MIN + (bits ushr 40).toFloat() / (1 shl 24) * (MAX - MIN)
    }
}
