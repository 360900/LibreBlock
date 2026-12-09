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

package org.libreblock.data.registries.blocks.light

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.StateFlags

/** Light properties of one state, see spec `block/state-flags` "Lighting". */
class StateLightProperties(private val flags: StateFlags) : LightProperties {
    override val propagatesLight = flags.damp < 15
    override val skylightEnters = flags.sky
    override val filtersSkylight = !flags.sky
    override val damp = flags.damp
    override val lightShape = flags.lightShape

    override fun propagatesLight(direction: Directions): Boolean {
        if (!propagatesLight) return false
        if (!flags.lightShape) return true
        return !flags.face(direction.ordinal).isFull
    }

    override fun equals(other: Any?): Boolean {
        if (other !is LightProperties) return false
        if (propagatesLight != other.propagatesLight || skylightEnters != other.skylightEnters || filtersSkylight != other.filtersSkylight || damp != other.damp) return false
        return Directions.VALUES.all { propagatesLight(it) == other.propagatesLight(it) }
    }

    override fun hashCode(): Int {
        var result = propagatesLight.hashCode()
        result = 31 * result + skylightEnters.hashCode()
        result = 31 * result + filtersSkylight.hashCode()
        result = 31 * result + damp
        for (direction in Directions.VALUES) result = 31 * result + propagatesLight(direction).hashCode()
        return result
    }
}
