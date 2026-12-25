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


package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.physics.VanillaMath

/** The extracted state of a living entity for one frame (rendering/entity-models behaviors 2, 9 to 12 and 19). */
class LivingRenderState {
    var partial = 0.0f
    var age = 0.0f
    var walkPosition = 0.0f
    /** The worn-head animation position: the living vehicle's walk position while riding one, otherwise the entity's own. */
    var headWalkPosition = 0.0f
    var walkSpeed = 0.0f
    /** Walk speed divisor: the fall-flying divisor from the entity velocity while gliding, otherwise 1. */
    var speedDivisor = 1.0f
    var bodyRotation = 0.0f
    var headYaw = 0.0f
    var headPitch = 0.0f
    var deathTime = 0.0f
    var hurt = false
    var baby = false
    var ageScale = 1.0f
    var scale = 1.0f
    var width = 0.0f
    var height = 0.0f
    var upsideDown = false
    var invisible = false
    var ghost = false
    var glowing = false
    var swing = 0.0f
    var swingArm = Arms.RIGHT
    /** The active swing's type, null without one. */
    var swingType: SwingTypes? = null
    var mainArm = Arms.RIGHT
    var mainHand: ItemStack? = null
    var offHand: ItemStack? = null
    var usingArm: Arms? = null
    var usingTicks = 0
    var sinceKineticHit = 0.0f
    var passenger = false
    var crouching = false
    var sleeping = false
    var bed: Directions? = null
    var sleepingEyeHeight = 1.62f
    var swimming = false
    var swimAmount = 0.0f
    var fallFlying = false
    var spinAttack = false
    var shaking = false
    var light = LightLevel.MAX

    val swingLeft get() = swingArm == Arms.LEFT

    fun extract(
        entity: LivingEntity,
        partial: Float,
        walkPosition: Float,
        walkSpeed: Float,
        flipped: Boolean,
        localSpectator: Boolean = false,
        outlinesKeyHeld: Boolean = false,
        invisible: Boolean = entity.isInvisible,
        rotation: EntityRotation = entity.renderInfo.rotation,
    ) {
        this.partial = partial
        age = entity.age + partial
        val vehicle = entity.attachment.vehicle
        passenger = vehicle != null
        val head = EntityRenderLogic.rotLerpDegrees(partial, entity.oldHeadYaw, entity.physics.headYaw)
        bodyRotation = if (vehicle is LivingEntity) EntityRenderLogic.ridingBodyRotation(vehicle.bodyRotation(partial), head) else entity.bodyRotation(partial)
        headYaw = VanillaMath.wrapDegrees(head - bodyRotation)
        headPitch = if (entity is LocalPlayerEntity) entity.physics.oldRotation.pitch + partial * (entity.physics.rotation.pitch - entity.physics.oldRotation.pitch) else rotation.pitch
        deathTime = if (entity.deathTime > 0) entity.deathTime + partial else 0.0f
        val dead = deathTime > 0.0f || entity.health <= 0.0
        this.walkPosition = if (passenger || dead) 0.0f else walkPosition
        headWalkPosition = if (vehicle is LivingEntity) vehicle.walk.position(partial) else walkPosition
        this.walkSpeed = if (passenger || dead) 0.0f else walkSpeed.coerceAtMost(1.0f)
        hurt = entity.hurtTime > 0 || entity.deathTime > 0
        baby = entity.isBabyForSize
        ageScale = if (baby) EntityAttachments.ageScale(entity.type) else 1.0f
        scale = entity.attributes[MinecraftAttributes.SCALE].toFloat()
        width = entity.dimensions.x
        height = entity.dimensions.y
        upsideDown = flipped
        if (flipped) {
            headYaw = -headYaw
            headPitch = -headPitch
        }
        this.invisible = invisible
        glowing = EntityRenderLogic.appearsGlowing(entity.hasGlowingEffect, entity is PlayerEntity, localSpectator, outlinesKeyHeld)
        val pose = entity.pose
        crouching = pose == Poses.SNEAKING
        sleeping = pose == Poses.SLEEPING
        bed = if (sleeping) entity.bedFacing else null
        sleepingEyeHeight = entity.standingEyeHeight
        swimming = entity.isVisuallySwimming
        swimAmount = entity.oldSwimAmount + partial * (entity.swimAmount - entity.oldSwimAmount)
        fallFlying = pose == Poses.ELYTRA_FLYING && entity.isFlyingWithElytra
        speedDivisor = if (fallFlying) HumanoidAnimation.fallFlyingDivisor(entity.physics.velocity.length2().toFloat()) else 1.0f
        spinAttack = entity.isRiptideAttacking
        mainArm = when (entity) {
            is Avatar -> entity.mainArm
            is Mob -> if (entity.isLeftHanded) Arms.LEFT else Arms.RIGHT
            else -> Arms.RIGHT
        }
        mainHand = entity.equipment[EquipmentSlots.MAIN_HAND]
        offHand = entity.equipment[EquipmentSlots.OFF_HAND]
        usingArm = entity.usingHand?.getArm(mainArm)
        usingTicks = entity.usingTicks
        sinceKineticHit = if (entity.lastKineticHit < 0) 0.0f else (entity.session.world.time.age - entity.lastKineticHit).toFloat() + partial
        swing = entity.swingAnimation(partial)
        swingArm = if (entity.swingingHand == Hands.MAIN) mainArm else mainArm.opposite()
        swingType = entity.swing.active?.type
    }

    /** The held stack of [arm]: the main hand on the main arm, otherwise the off hand. */
    fun hand(arm: Arms): ItemStack? = if (arm == mainArm) mainHand else offHand

    /** The spear use parameters of [arm] when the spear use rule selects it. */
    fun spearUse(arm: Arms): SpearAnimation.Use? {
        val data = ItemData.kineticWeaponUse(hand(arm), arm, usingArm, usingTicks) ?: return null
        return SpearAnimation.Use(SpearAnimation.kinetic(data), usingTicks.toFloat())
    }

    /** inventory/containers follow rule: the portrait's body yaw, head yaw and head pitch (0 while fall flying), drawn at entity scale 1. */
    fun portrait(pose: EntityPortrait.Pose) {
        bodyRotation = pose.bodyYaw
        val sign = if (upsideDown) -1.0f else 1.0f
        headYaw = sign * pose.headYaw
        headPitch = if (fallFlying) 0.0f else sign * pose.headPitch
        height /= scale
        scale = 1.0f
    }

    fun placement(flip: Float = 90.0f) = EntityRenderLogic.Placement(
        bodyRotation = bodyRotation + if (shaking) EntityRenderLogic.shakeWobble(age) else 0.0f,
        scale = scale,
        height = height,
        deathTime = deathTime,
        flip = flip,
        upsideDown = upsideDown,
        sleeping = sleeping,
        bedStep = bed?.vectorf,
        bedAngle = bed?.let { EntityRenderLogic.bedAngle(it) },
        sleepingEyeHeight = sleepingEyeHeight,
        autoSpin = spinAttack,
        pitch = headPitch,
        age = age,
    )

    companion object {
        const val FREEZE_TICKS = 140

        /** Behavior 10 and entity/interpolation-tracking rule 30b: the body yaw interpolated along the shortest arc. */
        fun LivingEntity.bodyRotation(partial: Float) = EntityRenderLogic.rotLerpDegrees(partial, oldBodyYaw, bodyYaw)

        fun Arms.opposite() = if (this == Arms.LEFT) Arms.RIGHT else Arms.LEFT
    }
}
