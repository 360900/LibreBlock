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

package org.libreblock.input.controls

import org.libreblock.data.abilities.Gamemodes
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * F3 key combinations (spec ui/controls, F3 debug keys)
 */
object DebugActions {

    /** Two decimals, half-up rounding of the exact binary value; a non-finite value (a broken position) keeps its plain text instead of failing */
    fun format(value: Double): String = if (!value.isFinite()) value.toString() else BigDecimal(value).setScale(2, RoundingMode.HALF_UP).toPlainString()

    fun copyLocation(dimension: String, x: Double, y: Double, z: Double, yaw: Float, pitch: Float): String {
        return "/execute in $dimension run tp @s ${format(x)} ${format(y)} ${format(z)} ${format(yaw.toDouble())} ${format(pitch.toDouble())}"
    }

    /** The game mode F3+N asks for */
    fun spectatorSwitch(current: Gamemodes, previous: Gamemodes?): Gamemodes {
        if (current != Gamemodes.SPECTATOR) return Gamemodes.SPECTATOR
        return previous ?: Gamemodes.CREATIVE
    }
}
