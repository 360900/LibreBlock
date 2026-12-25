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
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.tags.MinecraftTagTypes

/** Held-item queries of the humanoid mob poses. */
object MobItems {
    val BOW = minecraft("bow")
    val CROSSBOW = minecraft("crossbow")
    val SPEARS = minecraft("spears")

    fun mainHand(entity: LivingEntity, item: ResourceLocation) = entity.equipment[EquipmentSlots.MAIN_HAND]?.item?.identifier == item

    fun holds(entity: LivingEntity, item: ResourceLocation) = mainHand(entity, item) || entity.equipment[EquipmentSlots.OFF_HAND]?.item?.identifier == item

    fun mainHandEmpty(entity: LivingEntity) = entity.equipment[EquipmentSlots.MAIN_HAND] == null

    /** The arm pose of a humanoid mob for the item in [slot]: spear for a stab swing on that arm or an item in the item tag spears, otherwise empty. */
    fun pose(entity: LivingEntity, slot: EquipmentSlots): ArmPose {
        val hand = if (slot == EquipmentSlots.MAIN_HAND) Hands.MAIN else Hands.OFF
        if (entity.swing.active?.type == SwingTypes.STAB && entity.swingingHand == hand) return ArmPose.SPEAR
        val item = entity.equipment[slot]?.item ?: return ArmPose.EMPTY
        return if (entity.session.tags[MinecraftTagTypes.ITEM]?.isIn(SPEARS, item) == true) ArmPose.SPEAR else ArmPose.EMPTY
    }

    /** Behavior 44 for both arms: the main arm takes the main-hand pose, the other arm the off-hand pose. */
    fun poses(entity: LivingEntity, input: HumanoidAnimation.Input, mainArm: Arms) {
        val main = pose(entity, EquipmentSlots.MAIN_HAND)
        val off = pose(entity, EquipmentSlots.OFF_HAND)
        input.rightArm = if (mainArm == Arms.RIGHT) main else off
        input.leftArm = if (mainArm == Arms.RIGHT) off else main
    }
}
