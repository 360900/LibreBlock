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

package org.libreblock.data.entities.entities.properties.riding

import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import kotlin.math.sin

class ItemBasedSteering(
    private val data: EntityData,
    private val boostField: EntityDataField,
) {
    var boosting: Boolean = false
        private set
    var boostTime: Int = 0
    var boostTimeTotal: Int = 0
        private set

    fun onSynced(total: Int) {
        if (total > 0) {
            boosting = true
            boostTime = 0
            boostTimeTotal = total
        } else {
            boosting = false
            boostTime = 0
            boostTimeTotal = 0
        }
    }

    fun tickBoost() {
        if (!boosting) return
        if (boostTime > boostTimeTotal) {
            boosting = false
            data[boostField] = 0
        } else {
            boostTime++
        }
    }

    fun boostFactor(): Double {
        if (!boosting || boostTimeTotal <= 0) return 1.0
        return 1.0 + 1.15 * sin(boostTime.toDouble() / boostTimeTotal.toDouble() * Math.PI)
    }
}
