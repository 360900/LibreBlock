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


package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.text.score.EntityScoreFeature
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retexture
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMeshBuilder
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureListener
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager.Companion.isReallyWide
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Players and their skins (rendering/entity-models behaviors 30 to 37). */
open class PlayerRenderer<E : PlayerEntity>(renderer: EntitiesRenderer, entity: E) : LivingModelRenderer<E>(renderer, entity), DynamicTextureListener {
    var model: PlayerModel? = null
    var skin: DynamicTexture? = null
    protected var unloadModel = false
    private var pose: ModelPose? = null
    private val input = HumanoidAnimation.Input()
    private var flyingTicks = 0
    private var flyingAge = -1
    private val held = HeldItems.Layer(this)
    private val worn = WornHead.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.PLAYER, visibility = true)

    val score = EntityScoreFeature(this).register()

    init {
        entity.additional::properties.observe(this) { unloadModel = true }
    }

    private fun unloadModel() {
        val model = this.model ?: return
        this.model = null
        this.pose = null
        features -= model
        renderer.queue += { model.unload() }
        this.unloadModel = false
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        if (unloadModel) unloadModel()
        if (this.model == null) {
            this.model = createModel()
            model?.register()
        }
        if (entity.age != flyingAge) {
            flyingAge = entity.age
            flyingTicks = if (entity.isFlyingWithElytra) flyingTicks + 1 else 0
        }
        super.update(time, delta)
    }

    private fun setSkin(): SkinModel? {
        val skin = renderer.context.textures.skins.getSkin(entity, fetch = false, async = true) ?: return null
        this.skin?.removeListener(this)
        if (skin.texture.state == DynamicTextureState.LOADED) {
            this.skin = skin.texture
            if (skin.model == SkinModel.WIDE && renderer.profile.features.player.detectSlim) return if (skin.isReallyWide()) SkinModel.WIDE else SkinModel.SLIM
            return skin.model
        } else {
            this.skin = skin.default
            skin.texture.addListener(this)
        }

        return skin.model
    }

    private fun createModel(): PlayerModel? {
        val skin = setSkin() ?: return null
        return createModel(skin)
    }

    protected open fun createModel(skin: SkinModel): PlayerModel? {
        val definition = if (skin == SkinModel.SLIM) PlayerMeshes.SLIM else PlayerMeshes.WIDE
        val model = renderer.context.models.skeletal[if (skin == SkinModel.SLIM) CODE_SLIM else CODE_WIDE] ?: return null
        pose = ModelPose(definition)
        return PlayerModel(this, model, skin, definition)
    }

    override fun onDynamicTextureChange(texture: DynamicTexture): Boolean {
        if (texture.state != DynamicTextureState.LOADED) return false
        this.skin = texture
        return true
    }

    override fun scale(matrix: MMat4f) = matrix.scaleAssign(Vec3f(SCALE))

    override fun offset(state: LivingRenderState, matrix: MMat4f) {
        if (state.crouching) matrix.translateAssign(Vec3f(0.0f, PlayerMeshes.crouchOffset(state.scale), 0.0f))
    }

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        EntityRenderLogic.rotations(matrix, placement)
        if (placement.deathTime > 0.0f || placement.sleeping || placement.autoSpin) return
        if (state.fallFlying) {
            val scale = PlayerMeshes.flyingScale(flyingTicks + state.partial)
            matrix.rotateXAssign(EntityRenderLogic.rad(scale * (-90.0f - state.headPitch)))
            val vel = entity.physics.velocity
            val front = entity.renderInfo.rotation.front
            val yaw = PlayerMeshes.flyingYaw(vel.x.toFloat(), vel.z.toFloat(), front.x, front.z)
            if (yaw != 0.0f) matrix.rotateYAssign(yaw)
        } else if (state.swimming) {
            matrix.rotateXAssign(EntityRenderLogic.rad(-90.0f - state.headPitch))
            matrix.translateAssign(Vec3f(0.0f, -1.0f, 0.3f))
        }
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = this.model ?: return
        val pose = this.pose ?: return
        input.using = entity.usingHand?.getArm(state.mainArm)
        input.rightArm = armPose(Arms.RIGHT, state)
        input.leftArm = armPose(Arms.LEFT, state)
        if ((if (state.mainArm == Arms.RIGHT) input.rightArm else input.leftArm).twoHanded) {
            if (state.mainArm == Arms.RIGHT) input.leftArm = if (held(Arms.LEFT, state) == null) ArmPose.EMPTY else ArmPose.ITEM
            else input.rightArm = if (held(Arms.RIGHT, state) == null) ArmPose.EMPTY else ArmPose.ITEM
        }
        input.swimAmount = if (state.swimming) 1.0f else 0.0f
        HumanoidAnimation.setup(pose, state, input)
        val parts = entity.skinParts
        pose["hat"].visible = SkinParts.HAT in parts
        pose["jacket"].visible = SkinParts.JACKET in parts
        pose["left_sleeve"].visible = SkinParts.LEFT_SLEEVE in parts
        pose["right_sleeve"].visible = SkinParts.RIGHT_SLEEVE in parts
        pose["left_pants"].visible = SkinParts.LEFT_PANTS in parts
        pose["right_pants"].visible = SkinParts.RIGHT_PANTS in parts
        if (entity.gamemode == Gamemodes.SPECTATOR) for (part in SPECTATOR_HIDDEN) pose[part].visible = false
        if (!state.invisible || state.ghost) model.set(pose.poses(), MMat4f(base).unsafe, tint(state, light.value))
        if (entity.gamemode == Gamemodes.SPECTATOR) {
            held.hide()
            worn.hide()
        } else layers(state, base, pose, model.type == SkinModel.SLIM)
        if (state.spinAttack && entity.gamemode != Gamemodes.SPECTATOR) {
            val spinPose = spinPose.apply {
                reset()
                this["box_0"].yaw = EntityRenderLogic.rad(PlayerMeshes.spinBoxAngle(state.age, 0))
                this["box_1"].yaw = EntityRenderLogic.rad(PlayerMeshes.spinBoxAngle(state.age, 1))
            }
            submit(SPIN_ATTACK_MODEL.name, SPIN_ATTACK_MODEL.mesh, spinPose, base, tint = org.libreblock.data.text.formatting.color.ChatColors.WHITE.rgb())
        }
    }

    /** Behaviors 42 and 156: armor and held items; a used spyglass is drawn at the head instead. */
    private fun layers(state: LivingRenderState, base: MMat4f, pose: ModelPose, slim: Boolean) {
        armor.submit(this, base, pose, state.baby)
        held.submit(entity, state.mainArm, base, state.baby) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm, if (slim) 0.5f else 0.0f) }
        worn.submit(base, pose, state.baby, state.walkPosition)
        val arm = input.using ?: return
        val stack = held(arm, state) ?: return
        if (state.swing >= 0.00001f || stack.item.identifier != SPYGLASS) return
        held.head(arm, stack, MMat4f(base).apply { HeldItems.spyglass(this, pose, arm) })
    }

    private val spinPose by lazy { ModelPose(PlayerMeshes.SPIN_ATTACK) }

    private fun held(arm: Arms, state: LivingRenderState): ItemStack? {
        val hand = if (arm == state.mainArm) Hands.MAIN else Hands.OFF
        return entity.equipment[hand.slot]
    }

    /** Behavior 34; the use animation is chosen by item identifier since the client has no use-animation data. */
    private fun armPose(arm: Arms, state: LivingRenderState): ArmPose {
        val stack = held(arm, state) ?: return ArmPose.EMPTY
        if (input.using != arm) return ArmPose.ITEM
        return USE_POSES[stack.item.identifier] ?: ArmPose.ITEM
    }

    companion object : RegisteredEntityModelFactory<PlayerEntity>, Identified, SkeletalMeshBuilder {
        override val identifier get() = PlayerEntity.identifier
        val WIDE = minecraft("entities/player/wide").sModel()
        val SLIM = minecraft("entities/player/slim").sModel()
        val SKIN = minecraft("skin")
        val CODE_WIDE = libreblock("entity_model/player/wide")
        val CODE_SLIM = libreblock("entity_model/player/slim")
        val SPIN_ATTACK_MODEL = org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured("spin_attack", PlayerMeshes.SPIN_ATTACK, "trident/trident_riptide")
        const val SCALE = 0.9375f
        private val SPYGLASS = minecraft("spyglass")
        private val SPECTATOR_HIDDEN = arrayOf("body", "right_arm", "left_arm", "right_leg", "left_leg")
        private val USE_POSES = mapOf(
            minecraft("shield") to ArmPose.BLOCK,
            minecraft("bow") to ArmPose.BOW_AND_ARROW,
            minecraft("trident") to ArmPose.THROW_TRIDENT,
            minecraft("crossbow") to ArmPose.CROSSBOW_CHARGE,
            minecraft("spyglass") to ArmPose.SPYGLASS,
            minecraft("goat_horn") to ArmPose.TOOT_HORN,
            minecraft("brush") to ArmPose.BRUSH,
        )

        override fun create(renderer: EntitiesRenderer, entity: PlayerEntity) = PlayerRenderer(renderer, entity)
        override fun buildMesh(context: RenderContext) = PlayerModelMeshBuilder(context)

        override fun register(loader: ModelLoader) {
            val override = mapOf(SKIN to loader.context.textures.debugTexture) // disable textures, they all dynamic
            loader.skeletal.register(CODE_WIDE, SkeletalModelBuilder.build(PlayerMeshes.WIDE.retexture(SKIN)), override, this)
            loader.skeletal.register(CODE_SLIM, SkeletalModelBuilder.build(PlayerMeshes.SLIM.retexture(SKIN)), override, this)
            SPIN_ATTACK_MODEL.register(loader)
            HumanoidArmor.register(loader, HumanoidArmor.PLAYER)
        }
    }
}
