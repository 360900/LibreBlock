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

package org.libreblock.data.registries.effects.movement

import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.properties.categories.BeneficalEffect
import org.libreblock.data.registries.effects.properties.categories.HarmfulEffect
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb

interface MovementEffect {


    object Speed : StatusEffectType(), MovementEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("speed")
        override val color = 0x33EBFF.rgb()
    }

    object Slowness : StatusEffectType(), MovementEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("slowness")
        override val color = 0x8BAFE0.rgb()
    }

    object JumpBoost : StatusEffectType(), MovementEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("jump_boost")
        override val color = 0xFDFF84.rgb()
    }

    object Levitation : StatusEffectType(), MovementEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("levitation")
        override val color = 0xCEFFFF.rgb()
    }

    object SlowFalling : StatusEffectType(), MovementEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("slow_falling")
        override val color = 0xF3CFB9.rgb()
    }

    object DolphinsGrace : StatusEffectType(), MovementEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("dolphins_grace")
        override val color = 0x88A3BE.rgb()
    }

    object Weaving : StatusEffectType(), MovementEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("weaving")
        override val color = 0x78695A.rgb()
    }
}
