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

package org.libreblock.data.registries.effects.mining

import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.properties.categories.BeneficalEffect
import org.libreblock.data.registries.effects.properties.categories.HarmfulEffect
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb

interface MiningEffect {


    object Haste : StatusEffectType(), MiningEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("haste")
        override val color = 0xD9C043.rgb()
    }

    object MiningFatigue : StatusEffectType(), MiningEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("mining_fatigue")
        override val color = 0x4A4217.rgb()

        fun calculateSpeed(amplifier: Int): Float {
            return when (amplifier) {
                0 -> 0.3f
                1 -> 0.09f
                2 -> 0.0027f
                else -> 8.1E-4f
            }
        }
    }
}
