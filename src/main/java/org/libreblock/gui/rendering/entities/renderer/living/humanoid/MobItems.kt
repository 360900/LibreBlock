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

package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Held-item queries of the humanoid mob poses. */
object MobItems {
    val BOW = minecraft("bow")
    val CROSSBOW = minecraft("crossbow")

    fun mainHand(entity: LivingEntity, item: ResourceLocation) = entity.equipment[EquipmentSlots.MAIN_HAND]?.item?.identifier == item

    fun mainHandEmpty(entity: LivingEntity) = entity.equipment[EquipmentSlots.MAIN_HAND] == null

    fun offHandEmpty(entity: LivingEntity) = entity.equipment[EquipmentSlots.OFF_HAND] == null
}
