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

package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.math.interpolation.FloatInterpolation.interpolateLinear
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.AvatarCloak
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.entities.entities.player.SkinParts.Companion.pack
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.human.EquipmentLayers
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.Wings
import org.libreblock.gui.rendering.entities.renderer.projectile.ArrowRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager.Companion.isReallyWide
import org.libreblock.physics.entities.living.player.PlayerPhysics
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Players and mannequins drawn with their resolved skin, cape and ears (rendering/skins-capes sections 4 to 6). */
abstract class AvatarRenderer<E : Avatar>(renderer: EntitiesRenderer, entity: E) : LivingModelRenderer<E>(renderer, entity) {
    var model: PlayerModel? = null
    var skin: PlayerSkin? = null
        private set
    protected var pose: ModelPose? = null
    protected val input = HumanoidAnimation.Input()
    private val wings = Wings.Layer()
    private val spinPose by lazy { ModelPose(PlayerMeshes.SPIN_ATTACK) }

    protected abstract fun querySkin(): PlayerSkin?

    private fun unloadModel() {
        val model = this.model ?: return
        this.model = null
        this.pose = null
        features -= model
        renderer.queue += { model.unload() }
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        val skin = querySkin()
        if (skin != this.skin) {
            this.skin = skin
            if (model?.type != skin?.let { modelType(it) }) unloadModel()
        }
        if (this.model == null && skin != null) {
            this.model = createModel(modelType(skin))
            model?.register()
        }
        super.update(time, delta)
    }

    private fun modelType(skin: PlayerSkin): SkinModel {
        if (skin.model == SkinModel.WIDE && renderer.profile.features.player.detectSlim && !skin.isReallyWide()) return SkinModel.SLIM
        return skin.model
    }

    private fun createModel(skin: SkinModel): PlayerModel? {
        val slim = skin == SkinModel.SLIM
        val definition = if (slim) PlayerRenderer.AVATAR_SLIM else PlayerRenderer.AVATAR_WIDE
        val model = renderer.context.models.skeletal[if (slim) PlayerRenderer.CODE_SLIM else PlayerRenderer.CODE_WIDE] ?: return null
        pose = ModelPose(definition)
        return PlayerModel(this, model, skin, definition)
    }

    override fun scale(matrix: MMat4f) = matrix.scaleAssign(Vec3f(PlayerRenderer.SCALE))

    override val renderOffset: Vec3f get() = if (state.crouching) Vec3f(0.0f, PlayerMeshes.crouchOffset(state.scale), 0.0f) else Vec3f.EMPTY

    /** rendering/entity-light-shadows B10: the render offset is removed again before the shadow. */
    override val shadowOffset: Vec3f get() = Vec3f.EMPTY

    override fun offset(state: LivingRenderState, matrix: MMat4f) = matrix.translateAssign(renderOffset)

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        EntityRenderLogic.rotations(matrix, placement)
        if (state.fallFlying) {
            if (placement.autoSpin) return
            val vel = entity.physics.velocity
            val front = entity.renderInfo.rotation.front
            PlayerMeshes.fallFlying(matrix, PlayerMeshes.flyingScale(entity.fallFlyTicks + state.partial), state.headPitch, PlayerMeshes.flyingYaw(vel.x.toFloat(), vel.z.toFloat(), front.x, front.z))
        } else {
            if (state.swimAmount > 0.0f) matrix.rotateXAssign(EntityRenderLogic.rad(PlayerMeshes.swimPitch(state.swimAmount, state.headPitch, entity.inWater)))
            if (state.swimming) matrix.translateAssign(Vec3f(0.0f, -1.0f, 0.3f))
        }
    }

    protected fun held(arm: Arms, state: LivingRenderState): ItemStack? {
        val hand = if (arm == state.mainArm) Hands.MAIN else Hands.OFF
        return entity.equipment[hand.slot]
    }

    protected fun prepareInput(state: LivingRenderState) {
        input.using = entity.usingHand?.getArm(state.mainArm)
        input.rightArm = avatarArmPose(Arms.RIGHT, state)
        input.leftArm = avatarArmPose(Arms.LEFT, state)
        input.crossbowCharge = HumanoidAnimation.crossbowCharge(entity)
        if ((if (state.mainArm == Arms.RIGHT) input.rightArm else input.leftArm).twoHanded) {
            if (state.mainArm == Arms.RIGHT) input.leftArm = if (held(Arms.LEFT, state) == null) ArmPose.EMPTY else ArmPose.ITEM
            else input.rightArm = if (held(Arms.RIGHT, state) == null) ArmPose.EMPTY else ArmPose.ITEM
        }
        input.swimAmount = state.swimAmount
    }

    private fun avatarArmPose(arm: Arms, state: LivingRenderState) = armPose(entity, arm, state.mainArm)

    /** A used spyglass is drawn at the head instead of the hand. */
    protected fun submitSpyglass(state: LivingRenderState, base: MMat4f, pose: ModelPose, held: HeldItems.Layer) {
        val arm = input.using ?: return
        val stack = held(arm, state) ?: return
        if (state.swing >= 0.00001f || stack.item.identifier != SPYGLASS) return
        held.head(arm, stack, MMat4f(base).apply { HeldItems.spyglass(this, pose, arm) })
    }

    protected fun submitSpin(state: LivingRenderState, base: MMat4f) {
        if (!state.spinAttack) return
        val spinPose = spinPose.apply {
            reset()
            this["box_0"].yaw = EntityRenderLogic.rad(PlayerMeshes.spinBoxAngle(state.age, 0))
            this["box_1"].yaw = EntityRenderLogic.rad(PlayerMeshes.spinBoxAngle(state.age, 1))
        }
        submit(PlayerRenderer.SPIN_ATTACK_MODEL.name, PlayerRenderer.SPIN_ATTACK_MODEL.mesh, spinPose, base, tint = ChatColors.WHITE.rgb())
    }

    /** Applies the skin parts, cape and ears to [pose] and hands the frame to the model; a spectator only shows its head and hat. */
    protected fun submitAvatar(state: LivingRenderState, base: MMat4f, pose: ModelPose, spectator: Boolean, ears: Boolean) {
        val model = this.model ?: return
        val parts = entity.skinParts
        pose["hat"].visible = SkinParts.HAT in parts
        pose["jacket"].visible = SkinParts.JACKET in parts
        pose["left_sleeve"].visible = SkinParts.LEFT_SLEEVE in parts
        pose["right_sleeve"].visible = SkinParts.RIGHT_SLEEVE in parts
        pose["left_pants"].visible = SkinParts.LEFT_PANTS in parts
        pose["right_pants"].visible = SkinParts.RIGHT_PANTS in parts
        if (spectator) for (part in SPECTATOR_HIDDEN) pose[part].visible = false
        val layers = if (spectator) emptySet() else EquipmentLayers.of(entity.equipment[EquipmentSlots.CHEST], renderer.context.environment.assets)
        val mode = EntityRenderLogic.baseMode(state.invisible, state.ghost, state.glowing)
        val override = skin?.wingsTexture(SkinParts.CAPE in parts)
        val kept = if (spectator) emptyList() else this.wings.submit(this, base, state.baby, state.partial, state.crouching, override != null)
        val wings = kept.isNotEmpty()
        if (wings) Wings.pose(pose, this.wings.state.angles(state.partial), state.crouching)
        model.mask = PlayerModel.mask(parts.pack(), spectator, state.invisible, skin?.cape != null, layers, ears, wings)
        if (model.mask and SkinParts.CAPE.bitmask != 0) cape(state, pose, EquipmentLayers.HUMANOID in layers)
        model.set(if (mode != null || wings) pose.poses() else null, MMat4f(base).unsafe, lightColor, packedOverlay, mode == ModelDrawFeature.Mode.OUTLINE, override.takeIf { wings }, Wings.glint(kept), if (mode == null) 0.0f else EntityRenderLogic.baseAlpha(state.ghost))
    }

    /** The stuck arrows, at stable placements seeded by the entity id. */
    protected fun submitArrows(base: MMat4f, pose: ModelPose) = stuck(base, pose, entity.arrowCount, false, ArrowRenderer.NORMAL)

    /** The stuck stingers, the last layer, at stable placements seeded by the entity id. */
    protected fun submitStingers(base: MMat4f, pose: ModelPose) = stuck(base, pose, entity.stingerCount, true, STINGER)

    private fun stuck(base: MMat4f, pose: ModelPose, count: Int, stinger: Boolean, model: Textured) {
        for (placement in PlayerMeshes.stuckPlacements(entity.id ?: 0, count, stinger)) {
            submit(model.name, model.mesh, null, MMat4f(base).apply { PlayerMeshes.stuckTransform(this, pose[placement.part], placement) }, ChatColors.WHITE.rgb(), translucent = false, culled = true)
        }
    }

    /** rendering/skins-capes behaviors 37 to 39. */
    private fun cape(state: LivingRenderState, pose: ModelPose, armor: Boolean) {
        val entity = this.entity
        val info = entity.renderInfo
        val partial = state.partial
        val walk = if (entity is LocalPlayerEntity) interpolateLinear(partial, entity.physics.walkDistance0, entity.physics.walkDistance) else 0.0f
        val bob = (entity.physics as? PlayerPhysics<*>)?.let { interpolateLinear(partial, it.bob0, it.bob) } ?: 0.0f
        val angles = AvatarCloak.angles(entity.cloak.offset(partial, info.previousPosition, info.currentPosition), state.bodyRotation, entity.cloak.fallFlyingTicks, partial, walk, bob)
        val cape = pose["cape"]
        val rotation = PlayerMeshes.capeRotation(angles.pitch, angles.roll, angles.yaw)
        cape.rotation(rotation.x, rotation.y, rotation.z)
        if (!armor) return
        val body = pose["body"]
        val offset = PlayerMeshes.unrotate(PlayerMeshes.CAPE_ARMOR_OFFSET, body.pitch, body.yaw, body.roll)
        cape.offset(cape.rest.pivot.x + offset.x, cape.rest.pivot.y + offset.y, cape.rest.pivot.z + offset.z)
    }

    companion object {
        private val SPECTATOR_HIDDEN = arrayOf("body", "right_arm", "left_arm", "right_leg", "left_leg")
        private val SPYGLASS = minecraft("spyglass")
        val STINGER = Textured("bee_stinger", PlayerMeshes.STINGER, "bee/bee_stinger")

        fun armPose(entity: Avatar, arm: Arms, mainArm: Arms) = ArmPose.valueOf(entity.armPose(if (arm == mainArm) Hands.MAIN else Hands.OFF).name)

        /** Registers the stuck arrow and stinger models of behavior 32. */
        fun registerStuck(loader: ModelLoader) {
            ArrowRenderer.NORMAL.register(loader)
            STINGER.register(loader)
        }
    }
}
