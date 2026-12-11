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

package org.libreblock.data.registries.effects.other

import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.data.registries.effects.properties.categories.BeneficalEffect
import org.libreblock.data.registries.effects.properties.categories.HarmfulEffect
import org.libreblock.data.registries.effects.properties.categories.NeutralEffect
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb

interface OtherEffect {


    object WaterBreathing : StatusEffectType(), OtherEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("water_breathing")
        override val color = 0x98DAC0.rgb()
    }

    object Invisibility : StatusEffectType(), OtherEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("invisibility")
        override val color = 0xF6F6F6.rgb()
    }

    object Hunger : StatusEffectType(), OtherEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("hunger")
        override val color = 0x587653.rgb()
    }

    object Saturation : StatusEffectType(), OtherEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("saturation")
        override val color = 0xF82423.rgb()
    }

    object Glowing : StatusEffectType(), OtherEffect, Identified, Colored, NeutralEffect {
        override val identifier = minecraft("glowing")
        override val color = 0x94A061.rgb()
    }

    object Luck : StatusEffectType(), OtherEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("luck")
        override val color = 0x59C106.rgb()
    }

    object Unluck : StatusEffectType(), OtherEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("unluck")
        override val color = 0xC0A44D.rgb()
    }

    object ConduitPower : StatusEffectType(), OtherEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("conduit_power")
        override val color = 0x1DC2D1.rgb()
    }

    object BadOmen : StatusEffectType(), OtherEffect, Identified, Colored, NeutralEffect {
        override val identifier = minecraft("bad_omen")
        override val color = 0x0B6138.rgb()
    }

    object HeroOfTheVillage : StatusEffectType(), OtherEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("hero_of_the_village")
        override val color = 0x44FF44.rgb()
    }

    object TrialOmen : StatusEffectType(), OtherEffect, Identified, Colored, NeutralEffect {
        override val identifier = minecraft("trial_omen")
        override val color = 0x16A6A6.rgb()
    }

    object RaidOmen : StatusEffectType(), OtherEffect, Identified, Colored, NeutralEffect {
        override val identifier = minecraft("raid_omen")
        override val color = 0xDE4058.rgb()
    }

    object WindCharged : StatusEffectType(), OtherEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("wind_charged")
        override val color = 0xBDC9FF.rgb()
    }

    object Oozing : StatusEffectType(), OtherEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("oozing")
        override val color = 0x99FFA3.rgb()
    }

    object Infested : StatusEffectType(), OtherEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("infested")
        override val color = 0x8C9B8C.rgb()
    }

    object BreathOfTheNautilus : StatusEffectType(), OtherEffect, Identified, Colored, BeneficalEffect {
        override val identifier = minecraft("breath_of_the_nautilus")
        override val color = 0x00FFEE.rgb()
    }

    object Freezing : StatusEffectType(), OtherEffect, Identified, Colored, HarmfulEffect {
        override val identifier = minecraft("freezing")
        override val color = 0x9EEEEE.rgb()
    }
}
