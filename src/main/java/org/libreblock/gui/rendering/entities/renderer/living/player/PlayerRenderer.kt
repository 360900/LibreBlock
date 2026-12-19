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
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserveUtil.observer
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retexture
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimation
import org.libreblock.gui.rendering.entities.renderer.living.creature.ParrotRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import org.libreblock.gui.rendering.skeletal.mesh.SkeletalMeshBuilder
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.base.texture.skin.SkinLookup
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Players and their skins (rendering/entity-models behaviors 30 to 37, rendering/skins-capes). */
open class PlayerRenderer<E : PlayerEntity>(renderer: EntitiesRenderer, entity: E) : AvatarRenderer<E>(renderer, entity) {
    private var lookup: SkinLookup? = null
    private var entry: PlayerAdditional? = null
    private var observing = -1
    private val input = HumanoidAnimation.Input()
    private var flyingTicks = 0
    private var flyingAge = -1
    private val held = HeldItems.Layer(this)
    private val worn = WornHead.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.PLAYER, visibility = true)

    override val nameTagEars get() = (model?.mask ?: 0) and PlayerModelMeshBuilder.EARS_BIT != 0

    override fun querySkin(): PlayerSkin? {
        val entry = entity.resolveAdditional()
        if (entry !== this.entry) {
            this.entry?.let { it::properties.observer.unsafeCast<DataObserver<*>>() -= observing }
            this.entry = entry
            lookup = null
            observing = entry?.let { it::properties.observe(this) { lookup = null } } ?: -1
        }
        val lookup = this.lookup ?: renderer.context.textures.skins.lookup(entity).also { this.lookup = it }
        return lookup.get()
    }

    override fun update(time: ValueTimeMark, delta: Duration) {
        if (entity.age != flyingAge) {
            flyingAge = entity.age
            flyingTicks = if (entity.isFlyingWithElytra) flyingTicks + 1 else 0
        }
        super.update(time, delta)
    }

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        EntityRenderLogic.rotations(matrix, placement)
        if (state.fallFlying) {
            if (placement.autoSpin) return
            val vel = entity.physics.velocity
            val front = entity.renderInfo.rotation.front
            PlayerMeshes.fallFlying(matrix, PlayerMeshes.flyingScale(flyingTicks + state.partial), state.headPitch, PlayerMeshes.flyingYaw(vel.x.toFloat(), vel.z.toFloat(), front.x, front.z))
        } else {
            if (state.swimAmount > 0.0f) matrix.rotateXAssign(EntityRenderLogic.rad(PlayerMeshes.swimPitch(state.swimAmount, state.headPitch, entity.inWater)))
            if (state.swimming) matrix.translateAssign(Vec3f(0.0f, -1.0f, 0.3f))
        }
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = this.model ?: return
        val pose = this.pose ?: return
        input.using = entity.usingHand?.getArm(state.mainArm)
        input.rightArm = armPose(Arms.RIGHT, state)
        input.leftArm = armPose(Arms.LEFT, state)
        input.crossbowCharge = HumanoidAnimation.crossbowCharge(entity)
        if ((if (state.mainArm == Arms.RIGHT) input.rightArm else input.leftArm).twoHanded) {
            if (state.mainArm == Arms.RIGHT) input.leftArm = if (held(Arms.LEFT, state) == null) ArmPose.EMPTY else ArmPose.ITEM
            else input.rightArm = if (held(Arms.RIGHT, state) == null) ArmPose.EMPTY else ArmPose.ITEM
        }
        input.swimAmount = state.swimAmount
        HumanoidAnimation.setup(pose, state, input)
        submitAvatar(state, base, pose, entity.gamemode == Gamemodes.SPECTATOR, entity.additional.name == EARS_NAME)
        if (entity.gamemode == Gamemodes.SPECTATOR) {
            held.hide()
            worn.hide()
            return
        }
        layers(state, base, pose, model.type == SkinModel.SLIM)
        if (state.spinAttack) {
            val spinPose = spinPose.apply {
                reset()
                this["box_0"].yaw = EntityRenderLogic.rad(PlayerMeshes.spinBoxAngle(state.age, 0))
                this["box_1"].yaw = EntityRenderLogic.rad(PlayerMeshes.spinBoxAngle(state.age, 1))
            }
            submit(SPIN_ATTACK_MODEL.name, SPIN_ATTACK_MODEL.mesh, spinPose, base, tint = org.libreblock.data.text.formatting.color.ChatColors.WHITE.rgb())
        }
        submitStingers(base, pose)
    }

    /** Behaviors 42 and 156: armor and held items; a used spyglass is drawn at the head instead. */
    private fun layers(state: LivingRenderState, base: MMat4f, pose: ModelPose, slim: Boolean) {
        armor.submit(this, base, pose, state.baby)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm, if (slim) 0.5f else 0.0f) }
        submitArrows(base, pose)
        worn.submit(base, pose, state.baby, state.headWalkPosition)
        shoulderParrot(state, base, entity.leftShoulderParrot, 0.4f)
        shoulderParrot(state, base, entity.rightShoulderParrot, -0.4f)
        val arm = input.using ?: return
        val stack = held(arm, state) ?: return
        if (state.swing >= 0.00001f || stack.item.identifier != SPYGLASS) return
        held.head(arm, stack, MMat4f(base).apply { HeldItems.spyglass(this, pose, arm) })
    }

    private val spinPose by lazy { ModelPose(PlayerMeshes.SPIN_ATTACK) }
    private val parrotPose by lazy { ModelPose(ParrotRenderer.MESH) }

    /** Behavior 32: the shoulder parrot layer, in its on-shoulder pose with the player's animation inputs and flap 0. */
    private fun shoulderParrot(state: LivingRenderState, base: MMat4f, variant: Parrot.ParrotVariants?, x: Float) {
        val model = ParrotRenderer.VARIANTS[variant ?: return] ?: return
        parrotPose.reset()
        CreatureAnimation.parrot(parrotPose, CreatureAnimation.ParrotPose.ON_SHOULDER, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, 0.0f)
        submit(model.name, model.mesh, parrotPose, MMat4f(base).apply { translateAssign(Vec3f(x, if (state.crouching) -1.3f else -1.5f, 0.0f)) }, ChatColors.WHITE.rgb())
    }

    private fun held(arm: Arms, state: LivingRenderState): ItemStack? {
        val hand = if (arm == state.mainArm) Hands.MAIN else Hands.OFF
        return entity.equipment[hand.slot]
    }

    private fun armPose(arm: Arms, state: LivingRenderState) = armPose(entity, arm, state.mainArm)

    companion object : RegisteredEntityModelFactory<PlayerEntity>, Identified, SkeletalMeshBuilder {
        override val identifier get() = PlayerEntity.identifier
        val WIDE = minecraft("entities/player/wide").sModel()
        val SLIM = minecraft("entities/player/slim").sModel()
        val SKIN = minecraft("skin")
        val CAPE = minecraft("cape")
        val CODE_WIDE = libreblock("entity_model/player/wide")
        val CODE_SLIM = libreblock("entity_model/player/slim")
        val SPIN_ATTACK_MODEL = org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured("spin_attack", PlayerMeshes.SPIN_ATTACK, "trident/trident_riptide")
        const val SCALE = 0.9375f
        private val SPYGLASS = minecraft("spyglass")
        private const val EARS_NAME = "deadmau5"
        val AVATAR_WIDE by lazy { PlayerMeshes.avatar(false) }
        val AVATAR_SLIM by lazy { PlayerMeshes.avatar(true) }

        /** Behavior 34: the pose of [arm], chosen by the entity from its held items and use state. */
        fun armPose(entity: PlayerEntity, arm: Arms, mainArm: Arms) = ArmPose.valueOf(entity.armPose(if (arm == mainArm) Hands.MAIN else Hands.OFF).name)

        override fun create(renderer: EntitiesRenderer, entity: PlayerEntity) = PlayerRenderer(renderer, entity)
        override fun buildMesh(context: RenderContext) = PlayerModelMeshBuilder(context)

        override fun register(loader: ModelLoader) {
            val override = mapOf(SKIN to loader.context.textures.debugTexture) // disable textures, they all dynamic
            loader.skeletal.register(CODE_WIDE, SkeletalModelBuilder.build(AVATAR_WIDE.retexture(SKIN)), override, this)
            loader.skeletal.register(CODE_SLIM, SkeletalModelBuilder.build(AVATAR_SLIM.retexture(SKIN)), override, this)
            SPIN_ATTACK_MODEL.register(loader)
            registerStuck(loader)
            HumanoidArmor.register(loader, HumanoidArmor.PLAYER)
        }
    }
}
