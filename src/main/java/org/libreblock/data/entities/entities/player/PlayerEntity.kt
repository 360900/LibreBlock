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
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.SteppedInterpolator
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.ItemUseLifecycle
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.items.dye.DyeableItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

abstract class PlayerEntity(
    session: PlaySession,
    entityType: EntityType,
    data: EntityData,
    position: Vec3d = Vec3d.EMPTY,
    rotation: EntityRotation = EntityRotation.EMPTY,
    additional: PlayerAdditional,
) : Avatar(session, entityType, data, position, rotation) {
    private var resolvedAdditional: PlayerAdditional? = null

    /** Looks the player list entry up on demand and keeps the first entry it finds. */
    fun resolveAdditional(): PlayerAdditional? {
        resolvedAdditional?.let { return it }
        val found = uuid?.let { session.tabList.uuid[it] } ?: return null
        resolvedAdditional = found
        return found
    }

    /** The profile properties the skin is read from: the player list entry's. */
    open val skinProperties: PlayerProperties? get() = resolveAdditional()?.properties

    /** Forgets the entry found so far, so the next ask looks it up again. */
    fun forgetListEntry() {
        resolvedAdditional = null
    }

    var additional: PlayerAdditional = additional
        get() = resolveAdditional() ?: field
        private set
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


    override val canRaycast: Boolean get() = super.canRaycast && gamemode != Gamemodes.SPECTATOR

    /** The entry's game mode; survival, which is neither spectator nor creative, without an entry. */
    @get:SynchronizedEntityData
    open val gamemode: Gamemodes
        get() = resolveAdditional()?.gamemode ?: Gamemodes.SURVIVAL

    open val isSpectator: Boolean get() = gamemode == Gamemodes.SPECTATOR

    /** The player-list entry's game mode, null when there is no entry. */
    open val listGamemode: Gamemodes?
        get() = resolveAdditional()?.gamemode

    @get:SynchronizedEntityData
    val playerAbsorptionHearts: Float
        get() = data.get(ABSORPTION_HEARTS_DATA, 0.0f)

    @get:SynchronizedEntityData
    val score: Int
        get() = data.get(SCORE_DATA, 0)

    protected var aabbPose = pose
    private var aabbScale = Float.NaN
    override var defaultAABB: AABB? = null
        get() {
            val pose = pose
            val scale = sizeScale
            if (aabbPose == pose && aabbScale == scale) return field
            field = createDefaultAABB()
            aabbPose = pose
            aabbScale = scale
            return field
        }

    override val isNameVisible get() = true
    override val name: ChatComponent? get() = additional.tabDisplayName

    /** Shoulder parrot variants, absent when no parrot rides there (protocol/entity-metadata, Parrot shoulder). */
    @get:SynchronizedEntityData
    val leftShoulderParrot: Parrot.ParrotVariants?
        get() = shoulderParrot(LEFT_SHOULDER_DATA_DATA)

    @get:SynchronizedEntityData
    val rightShoulderParrot: Parrot.ParrotVariants?
        get() = shoulderParrot(RIGHT_SHOULDER_DATA_DATA)

    private fun shoulderParrot(field: EntityDataField) = data.get<Int?>(field, null)?.let { Parrot.ParrotVariants.VALUES[it.coerceIn(0, Parrot.ParrotVariants.VALUES.lastIndex)] }

    @get:SynchronizedEntityData
    open val lastDeathPosition: GlobalPosition?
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

    protected fun tickCloak() = cloak.tick(physics.position, isFlyingWithElytra)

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

    fun stopSleepingWithoutWakeUpdate() {
        data[BED_POSITION_DATA] = null
        if (pose == Poses.SLEEPING) {
            data[POSE_DATA] = Poses.STANDING
        }
    }

    override fun createInterpolator(): EntityInterpolator = SteppedInterpolator(this, PLAYER_STEPS, PLAYER_WEIGHT)

    open var reducedDebugInfo = false

    /** Active fishing hook (entity/interpolation-tracking 10c and 11b). */
    var fishing: FishingBobber? = null

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            9 -> if (tracksRemoteUse) ItemUseLifecycle.completeFromServer(RemoteUseCallbacks(this, remoteUse))
            22 -> reducedDebugInfo = true
            23 -> reducedDebugInfo = false
            else -> return super.handleEvent(id)
        }
        return true
    }

    override val maxBodyDifference: Float get() = if (isBlocking) 15.0f else super.maxBodyDifference

    override val team: Team? get() = additional.team

    /** Whether this player may harm [other]: not when both are in one team without friendly fire. */
    fun canHarm(other: PlayerEntity): Boolean {
        val team = team ?: return true
        return team.friendlyFire || other.team !== team
    }

    companion object : Identified {
        override val identifier = minecraft("player")

        private val ABSORPTION_HEARTS_DATA = EntityDataField("PLAYER_ABSORPTION_HEARTS")
        private val SCORE_DATA = EntityDataField("PLAYER_SCORE")
        private val LEFT_SHOULDER_DATA_DATA = EntityDataField("PLAYER_LEFT_SHOULDER_DATA")
        private val RIGHT_SHOULDER_DATA_DATA = EntityDataField("PLAYER_RIGHT_SHOULDER_DATA")
        internal val DATA_DEFAULTS = mapOf(ABSORPTION_HEARTS_DATA to 0.0f, SCORE_DATA to 0)
        internal val EXTRA_FIELDS = listOf(LEFT_SHOULDER_DATA_DATA, RIGHT_SHOULDER_DATA_DATA)
        private val LAST_DEATH_POSITION_DATA = EntityDataField("PLAYER_LAST_DEATH_POSITION")
        val SKIN_PARTS_DATA = Avatar.SKIN_PARTS_DATA
        val MAIN_ARM_DATA = Avatar.MAIN_ARM_DATA

        private val SNEAKING = Vec2f(0.6f, 1.5f)
        private val CROSSBOW = minecraft("crossbow")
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
