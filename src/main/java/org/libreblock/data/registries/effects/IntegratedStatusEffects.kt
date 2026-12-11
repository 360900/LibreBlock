/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.effects

import org.libreblock.data.registries.effects.damage.DamageEffect
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.integrated.SingletonIntegratedRegistry

object IntegratedStatusEffects : SingletonIntegratedRegistry<StatusEffectType>(
    DamageEffect.Absorption,
    DamageEffect.FireResistance,
    DamageEffect.HealthBoost,
    DamageEffect.InstantDamage,
    DamageEffect.InstantHealth,
    DamageEffect.Poison,
    DamageEffect.Regeneration,
    DamageEffect.Resistance,
    DamageEffect.Strength,
    DamageEffect.Weakness,
    DamageEffect.Wither,

    MiningEffect.Haste,
    MiningEffect.MiningFatigue,

    MovementEffect.Speed,
    MovementEffect.Slowness,
    MovementEffect.JumpBoost,
    MovementEffect.Levitation,
    MovementEffect.SlowFalling,
    MovementEffect.DolphinsGrace,
    MovementEffect.Weaving,

    VisionEffect.Blindness,
    VisionEffect.Darkness,
    VisionEffect.Nausea,
    VisionEffect.NightVision,

    OtherEffect.BadOmen,
    OtherEffect.ConduitPower,
    OtherEffect.Glowing,
    OtherEffect.HeroOfTheVillage,
    OtherEffect.Hunger,
    OtherEffect.Invisibility,
    OtherEffect.Luck,
    OtherEffect.Saturation,
    OtherEffect.Unluck,
    OtherEffect.WaterBreathing,
    OtherEffect.TrialOmen,
    OtherEffect.RaidOmen,
    OtherEffect.WindCharged,
    OtherEffect.Oozing,
    OtherEffect.Infested,
    OtherEffect.BreathOfTheNautilus,
    OtherEffect.Freezing,
)
