/*
 * OpenBlock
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

package org.openblock.data.registries.enchantment

import org.openblock.data.registries.enchantment.armor.ArmorEnchantment
import org.openblock.data.registries.enchantment.armor.MovementEnchantment
import org.openblock.data.registries.enchantment.tool.MiningEnchantment
import org.openblock.data.registries.enchantment.tool.ToolEnchantment
import org.openblock.data.registries.enchantment.tool.weapon.WeaponEnchantment
import org.openblock.data.registries.integrated.SingletonIntegratedRegistry

object IntegratedEnchantments : SingletonIntegratedRegistry<Enchantment>(

    ArmorEnchantment.AquaAffinity,

    MovementEnchantment.DepthStrider,
    MovementEnchantment.SoulSpeed,
    MovementEnchantment.SwiftSneak,

    MiningEnchantment.Efficiency,

    WeaponEnchantment.Sharpness,
    WeaponEnchantment.Infinity,

    ToolEnchantment.Unbreaking,
)
