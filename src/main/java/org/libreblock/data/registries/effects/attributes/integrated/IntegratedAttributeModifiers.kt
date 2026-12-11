/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.effects.attributes.integrated

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes


object IntegratedAttributeModifiers {
    val SPRINT_SPEED_BOOST = IntegratedAttribute(MinecraftAttributes.MOVEMENT_SPEED, "Sprinting speed boost", minecraft("sprinting"), 0.3f.toDouble(), AttributeOperations.MULTIPLY_TOTAL)
    val STRIDER_SUFFOCATING = IntegratedAttribute(MinecraftAttributes.MOVEMENT_SPEED, "Strider suffocating", minecraft("suffocating"), -0.34, AttributeOperations.MULTIPLY_BASE)
    val POWDER_SNOW_SLOW = minecraft("powder_snow")
}
