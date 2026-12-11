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

package org.libreblock.data.registries.effects.damage

import org.libreblock.data.registries.effects.InstantEffect
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.properties.categories.BeneficalEffect
import org.libreblock.data.registries.effects.properties.categories.HarmfulEffect
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb

interface DamageEffect {


    object Strength : StatusEffectType(), DamageEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("strength")
        override val color = 0xFFC700.rgb()
    }

    object InstantHealth : StatusEffectType(), DamageEffect, Identified, Colored, BeneficalEffect, InstantEffect {
        override val identifier = minecraft("instant_health")
        override val color = 0xF82423.rgb()
    }

    object InstantDamage : StatusEffectType(), DamageEffect, Identified, Colored, HarmfulEffect, InstantEffect {
        override val identifier = minecraft("instant_damage")
        override val color = 0xA9656A.rgb()
    }

    object Regeneration : StatusEffectType(), DamageEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("regeneration")
        override val color = 0xCD5CAB.rgb()
    }

    object Resistance : StatusEffectType(), DamageEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("resistance")
        override val color = 0x9146F0.rgb()
    }

    object FireResistance : StatusEffectType(), DamageEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("fire_resistance")
        override val color = 0xFF9900.rgb()
    }

    object Weakness : StatusEffectType(), DamageEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("weakness")
        override val color = 0x484D48.rgb()
    }

    object Poison : StatusEffectType(), DamageEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("poison")
        override val color = 0x87A363.rgb()
    }

    object Wither : StatusEffectType(), DamageEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("wither")
        override val color = 0x736156.rgb()
    }

    object HealthBoost : StatusEffectType(), DamageEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("health_boost")
        override val color = 0xF87D23.rgb()
    }

    object Absorption : StatusEffectType(), DamageEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("absorption")
        override val color = 0x2552A5.rgb()
    }
}
