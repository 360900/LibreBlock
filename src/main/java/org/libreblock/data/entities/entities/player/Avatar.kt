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
package org.libreblock.data.entities.entities.player

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.observer.set.SetObserver.Companion.observedSet
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.protocol.network.session.play.PlaySession

abstract class Avatar(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : LivingEntity(session, entityType, data, position, rotation) {
    override fun vehicleAttachment(vehicle: Entity) = if (pose == Poses.STANDING || pose == Poses.SNEAKING) Vec3d(0.0, 0.6 * sizeScale.toDouble(), 0.0) else Vec3d.EMPTY


    protected open val defaultSkinParts: Int get() = 0x00
    val skinParts: MutableSet<SkinParts> by observedSet(SkinParts.VALUES.filter { defaultSkinParts.isBitMask(it.bitmask) }.toMutableSet())
    val cloak = AvatarCloak()

    private var mainArmId by data(MAIN_ARM_DATA, 0x01) { it.toInt() }

    @get:SynchronizedEntityData
    open val mainArm: Arms
        get() = if (mainArmId == 0x01) Arms.RIGHT else Arms.LEFT

    protected open fun updateSkinParts(flags: Int) {
        for (part in SkinParts.VALUES) {
            if (flags.isBitMask(part.bitmask)) {
                skinParts += part
            } else {
                skinParts -= part
            }
        }
    }

    init {
        data.observe(SKIN_PARTS_DATA) { raw: Any? -> updateSkinParts(raw?.toInt() ?: defaultSkinParts) }
    }

    enum class ArmPose {
        EMPTY,
        ITEM,
        BLOCK,
        BOW_AND_ARROW,
        THROW_TRIDENT,
        CROSSBOW_CHARGE,
        CROSSBOW_HOLD,
        SPYGLASS,
        TOOT_HORN,
        BRUSH,
        SPEAR,
    }

    /** A charged crossbow holds; the using hand with use ticks left takes its use animation's pose; otherwise the spear use rule selects spear. */
    fun armPose(hand: Hands): ArmPose {
        val stack = equipment[hand.slot] ?: return ArmPose.EMPTY
        if (stack.item.identifier == CROSSBOW && ItemData.templates(stack, "minecraft:charged_projectiles").isNotEmpty() && swing.active == null) return ArmPose.CROSSBOW_HOLD
        if (usingHand == hand && PerItemPredictions.useDuration(stack, session.registries) - usingTicks > 0) {
            return when (PerItemPredictions.useAnimation(stack)) {
                "block" -> ArmPose.BLOCK
                "bow" -> ArmPose.BOW_AND_ARROW
                "trident" -> ArmPose.THROW_TRIDENT
                "crossbow" -> ArmPose.CROSSBOW_CHARGE
                "spyglass" -> ArmPose.SPYGLASS
                "toot_horn" -> ArmPose.TOOT_HORN
                "brush" -> ArmPose.BRUSH
                "spear" -> ArmPose.SPEAR
                else -> ArmPose.ITEM
            }
        }
        if (ItemData.kineticWeaponUse(stack, hand, usingHand, usingTicks) != null) return ArmPose.SPEAR
        return ArmPose.ITEM
    }

    companion object {
        private val CROSSBOW = minecraft("crossbow")
        val SKIN_PARTS_DATA = EntityDataField("PLAYER_SKIN_PARTS_FLAGS")
        val MAIN_ARM_DATA = EntityDataField("PLAYER_SKIN_MAIN_HAND")
    }
}
