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
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.SkeletalModelBuilder
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retexture
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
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

/** Players and their skins (rendering/entity-models behaviors 30 to 37, rendering/skins-capes). */
open class PlayerRenderer<E : PlayerEntity>(renderer: EntitiesRenderer, entity: E) : AvatarRenderer<E>(renderer, entity) {
    private var lookup: SkinLookup? = null
    private var entry: PlayerAdditional? = null
    private var observing = -1
    private val held = HeldItems.Layer(this)
    private val worn = WornHead.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.PLAYER, visibility = true)

    override val nameTagEars get() = (model?.mask ?: 0) and PlayerModelMeshBuilder.EARS_BIT != 0

    override fun querySkin(): PlayerSkin? {
        val entry = entity.resolveAdditional()
        if (entry !== this.entry) {
            forgetEntry()
            this.entry = entry
            lookup = null
            observing = entry?.let { it::properties.observe(this) { lookup = null } } ?: -1
        }
        val lookup = this.lookup ?: renderer.context.textures.skins.lookup(entity).also { this.lookup = it }
        return lookup.get()
    }

    private fun forgetEntry() {
        entry?.let { it::properties.observer.unsafeCast<DataObserver<*>>() -= observing }
        entry = null
    }

    /** The list entry outlives this renderer, its observer would keep the entity and the world around it. */
    override fun unload() {
        super.unload()
        forgetEntry()
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = this.model ?: return
        val pose = this.pose ?: return
        prepareInput(state)
        HumanoidAnimation.setup(pose, state, input)
        submitAvatar(state, base, pose, entity.gamemode == Gamemodes.SPECTATOR, entity.additional.name == EARS_NAME)
        if (entity.gamemode == Gamemodes.SPECTATOR) {
            held.hide()
            worn.hide()
            return
        }
        layers(state, base, pose, model.type == SkinModel.SLIM)
        submitSpin(state, base)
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
        submitSpyglass(state, base, pose, held)
    }

    private val parrotPose by lazy { ModelPose(ParrotRenderer.MESH) }

    /** Behavior 32: the shoulder parrot layer, in its on-shoulder pose with the player's animation inputs and flap 0. */
    private fun shoulderParrot(state: LivingRenderState, base: MMat4f, variant: Parrot.ParrotVariants?, x: Float) {
        val model = ParrotRenderer.VARIANTS[variant ?: return] ?: return
        parrotPose.reset()
        CreatureAnimation.parrot(parrotPose, CreatureAnimation.ParrotPose.ON_SHOULDER, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, 0.0f)
        submit(model.name, model.mesh, parrotPose, MMat4f(base).apply { translateAssign(Vec3f(x, if (state.crouching) -1.3f else -1.5f, 0.0f)) }, ChatColors.WHITE.rgb())
    }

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
        private const val EARS_NAME = "deadmau5"
        val AVATAR_WIDE by lazy { PlayerMeshes.avatar(false) }
        val AVATAR_SLIM by lazy { PlayerMeshes.avatar(true) }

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
