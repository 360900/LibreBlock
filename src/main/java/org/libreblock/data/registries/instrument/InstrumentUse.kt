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

package org.libreblock.data.registries.instrument

import kotlin.math.floor

/** Using an item with an instrument from the synchronized `minecraft:instrument` registry (data/synced-registries, 5.15). */
data class InstrumentUse(val ticks: Int, val cooldown: Int, val volume: Float, val pitch: Float = 1.0f) {

    companion object {
        fun of(useDuration: Float, range: Float): InstrumentUse {
            val ticks = floor(useDuration * 20.0f).toInt()
            return InstrumentUse(ticks, if (useDuration > 0.0f) ticks else 0, range / 16.0f)
        }

        fun of(data: Map<*, *>) = of((data["use_duration"] as Number).toFloat(), (data["range"] as Number).toFloat())
    }
}
