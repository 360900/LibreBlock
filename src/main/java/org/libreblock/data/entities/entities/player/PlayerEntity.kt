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
package org.libreblock.data.entities.entities.player

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.EntityAnimations
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.SteppedInterpolator
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.dye.DyeableItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

abstract class PlayerEntity(
    session: PlaySession,
    entityType: EntityType,
    data: EntityData,
    position: Vec3d = Vec3d.EMPTY,
    rotation: EntityRotation = EntityRotation.EMPTY,
    val additional: PlayerAdditional,
) : Avatar(session, entityType, data, position, rotation) {
    override val soundSource: SoundCategories get() = SoundCategories.PLAYER

    override val dimensions: Vec2f
        get() = getDimensions(pose ?: Poses.STANDING) ?: Vec2f(type.width, type.height)

    override fun getDimensions(pose: Poses): Vec2f? {
        if (pose == Poses.DYING || pose == Poses.SLEEPING) return DIMENSIONS[pose]
        val size = if (pose == Poses.SNEAKING) SNEAKING else DIMENSIONS[pose] ?: DIMENSIONS[Poses.STANDING]!!
        return size.times(sizeScale)
    }

    override val eyeHeight: Float
        get() = when (pose) {
            Poses.SLEEPING -> 0.2f
            Poses.DYING -> 1.62f
            Poses.SNEAKING -> 1.27f * sizeScale
            Poses.ELYTRA_FLYING, Poses.SWIMMING, Poses.SPIN_ATTACK -> 0.4f * sizeScale
            else -> 1.62f * sizeScale
        }

    override val heightOffset: Double get() = -0.35

    override val canRaycast: Boolean get() = super.canRaycast && gamemode != Gamemodes.SPECTATOR

    @get:SynchronizedEntityData
    val gamemode: Gamemodes
        get() = additional.gamemode

    @get:SynchronizedEntityData
    val playerAbsorptionHearts: Float
        get() = data.get(ABSORPTION_HEARTS_DATA, 0.0f)

    @get:SynchronizedEntityData
    val score: Int
        get() = data.get(SCORE_DATA, 0)

    protected var aabbPose = pose
    override var defaultAABB: AABB? = createDefaultAABB()
        get() {
            val pose = pose
            if (aabbPose == pose) return field
            field = createDefaultAABB()
            aabbPose = pose
            return field
        }

    override val isNameVisible get() = true
    override val name: ChatComponent? get() = additional.tabDisplayName

    @get:SynchronizedEntityData
    val leftShoulderData: JsonObject?
        get() = data.get(LEFT_SHOULDER_DATA_DATA, null)

    @get:SynchronizedEntityData
    val rightShoulderData: JsonObject?
        get() = data.get(RIGHT_SHOULDER_DATA_DATA, null)

    @get:SynchronizedEntityData
    val lastDeathPosition: GlobalPosition?
        get() = data.get(LAST_DEATH_POSITION_DATA, null)

    override val hitboxColor: RGBAColor
        get() {
            if (this.isInvisible) {
                return ChatColors.GREEN
            }
            val chestPlate = equipment[EquipmentSlots.CHEST]
            if (chestPlate != null && chestPlate.item is DyeableItem) {
                chestPlate.display?.dyeColor?.let { return it.rgba() }
            }
            additional.team?.formatting?.color?.let { return it.rgba() }
            return ChatColors.RED
        }

    override fun createPhysics(): PlayerPhysics<*> = PlayerPhysics(this)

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

    fun armPose(hand: Hands): ArmPose {
        val stack = equipment[hand.slot] ?: return ArmPose.EMPTY
        val isUsingThis = usingHand == hand
        val id = stack.item.identifier
        val hasBlocksAttacks = BLOCKS_ATTACKS !in stack.components.removed && (BLOCKS_ATTACKS in stack.components.added || id == SHIELD)
        if (isUsingThis && hasBlocksAttacks) return ArmPose.BLOCK
        if (id == CROSSBOW) {
            val charged = (stack.components[CHARGED_PROJECTILES] as? List<*>)?.isNotEmpty() == true
            if (charged && swing.active == null) return ArmPose.CROSSBOW_HOLD
            if (isUsingThis) return ArmPose.CROSSBOW_CHARGE
        }
        if (isUsingThis) {
            return when (id) {
                BOW -> ArmPose.BOW_AND_ARROW
                TRIDENT -> ArmPose.THROW_TRIDENT
                SPYGLASS -> ArmPose.SPYGLASS
                GOAT_HORN -> ArmPose.TOOT_HORN
                BRUSH -> ArmPose.BRUSH
                else -> if (KINETIC_WEAPON in stack.components.added && KINETIC_WEAPON !in stack.components.removed) ArmPose.SPEAR else ArmPose.ITEM
            }
        }
        return ArmPose.ITEM
    }

    fun stopSleepingWithoutWakeUpdate() {
        data[BED_POSITION_DATA] = null
        if (pose == Poses.SLEEPING) {
            data[POSE_DATA] = Poses.STANDING
        }
    }

    fun swingHand(hand: Hands) {
        val arm = hand.getArm(mainArm)
        renderer?.nullCast<PlayerRenderer<*>>()?.model?.arm?.swing(arm)
    }

    override fun handleAnimation(animation: EntityAnimations) {
        when (animation) {
            EntityAnimations.SWING_MAIN_ARM -> swingHand(Hands.MAIN)
            EntityAnimations.SWING_OFF_ARM -> swingHand(Hands.OFF)
            else -> Unit
        }
        super.handleAnimation(animation)
    }

    override fun createInterpolator(): EntityInterpolator = SteppedInterpolator(this, PLAYER_STEPS, PLAYER_WEIGHT)

    open var reducedDebugInfo = false

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            9 -> Unit
            22 -> reducedDebugInfo = true
            23 -> reducedDebugInfo = false
            else -> return super.handleEvent(id)
        }
        return true
    }

    override val maxBodyDifference: Float get() = if (isBlocking) 15.0f else super.maxBodyDifference

    override fun isVisibleTo(camera: Entity): Boolean {
        return when {
            super.isVisibleTo(camera) -> true
            camera !is PlayerEntity -> false
            else -> {
                val team = additional.team ?: return false
                return team.canSee(camera.additional.team)
            }
        }
    }

    companion object : Identified {
        override val identifier = minecraft("player")

        private val ABSORPTION_HEARTS_DATA = EntityDataField("PLAYER_ABSORPTION_HEARTS")
        private val SCORE_DATA = EntityDataField("PLAYER_SCORE")
        private val LEFT_SHOULDER_DATA_DATA = EntityDataField("PLAYER_LEFT_SHOULDER_DATA")
        private val RIGHT_SHOULDER_DATA_DATA = EntityDataField("PLAYER_RIGHT_SHOULDER_DATA")
        private val LAST_DEATH_POSITION_DATA = EntityDataField("PLAYER_LAST_DEATH_POSITION")
        val SKIN_PARTS_DATA = Avatar.SKIN_PARTS_DATA
        val MAIN_ARM_DATA = Avatar.MAIN_ARM_DATA

        private val SNEAKING = Vec2f(0.6f, 1.5f)
        private val BLOCKS_ATTACKS = minecraft("blocks_attacks")
        private val CHARGED_PROJECTILES = minecraft("charged_projectiles")
        private val KINETIC_WEAPON = minecraft("kinetic_weapon")
        private val SHIELD = minecraft("shield")
        private val BOW = minecraft("bow")
        private val CROSSBOW = minecraft("crossbow")
        private val TRIDENT = minecraft("trident")
        private val SPYGLASS = minecraft("spyglass")
        private val GOAT_HORN = minecraft("goat_horn")
        private val BRUSH = minecraft("brush")
        const val PLAYER_STEPS = 3
        const val PLAYER_WEIGHT = 2

        private val DIMENSIONS: Map<Poses, Vec2f> = EnumMap(mapOf(
            Poses.STANDING to Vec2f(0.6f, 1.8f),
            Poses.SLEEPING to Vec2f(0.2f, 0.2f),
            Poses.ELYTRA_FLYING to Vec2f(0.6f, 0.6f),
            Poses.SWIMMING to Vec2f(0.6f, 0.6f),
            Poses.SPIN_ATTACK to Vec2f(0.6f, 0.6f),
            Poses.DYING to Vec2f(0.2f, 0.2f),
        ))
    }
}
