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

package org.libreblock.gui.rendering

import org.libreblock.camera.target.TargetHandler
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.MissTarget
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.block.BlockEntityRenderGate
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.entities.entities.projectile.ProjectileMotion
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.blocks.shapes.collision.context.ParticleCollisionContext
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.fluid.FluidFlow
import org.libreblock.data.registries.fluid.FluidStates
import org.libreblock.data.registries.fluid.handler.FluidLeaveHandler
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.shapes.collision.CollisionShape
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.world.ambient.AmbientDisplay
import org.libreblock.data.world.ambient.AmbientEmit
import org.libreblock.data.world.ambient.BlockEmitters
import org.libreblock.data.world.audio.BiomeLoopSound
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.TickableSoundInstance
import org.libreblock.data.world.chunk.light.PendingLightLayers
import org.libreblock.gui.rendering.accessibility.AccessibilityEffects
import org.libreblock.gui.rendering.camera.arm.HandFog
import org.libreblock.gui.rendering.camera.arm.HandTransforms
import org.libreblock.gui.rendering.camera.arm.UseAnimations
import org.libreblock.gui.rendering.camera.fog.FogCalculator
import org.libreblock.gui.rendering.camera.fog.FogInput
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.camera.fog.FogResult
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderWall
import org.libreblock.gui.rendering.chunk.entities.model.MovingBlockMesh
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.chunk.sections.ChunkUpdatePriority
import org.libreblock.gui.rendering.chunk.sections.SectionCompileQueue
import org.libreblock.gui.rendering.chunk.sections.SectionReach
import org.libreblock.gui.rendering.chunk.sections.SectionSelection
import org.libreblock.gui.rendering.chunk.sections.SectionSnapshot
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimation
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.MobItems
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PoseCache
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.QuadrupedAnimation
import org.libreblock.gui.rendering.glint.GlintVertexConsumer
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.BookViewScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreens
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.SignEditScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenInterruption
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatLayout
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.TutorialHost
import org.libreblock.gui.rendering.input.CameraInput
import org.libreblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.libreblock.gui.rendering.map.FirstPersonMapLayout
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.item.GlintKind
import org.libreblock.gui.rendering.models.item.ItemBounds
import org.libreblock.gui.rendering.models.item.ItemRenderState
import org.libreblock.gui.rendering.models.item.ItemResolveContext
import org.libreblock.gui.rendering.models.item.ItemStackComponents
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.item.SortedItemMesh
import org.libreblock.gui.rendering.particle.ParticleLayers
import org.libreblock.gui.rendering.particle.ParticleLight
import org.libreblock.gui.rendering.particle.ParticleMath
import org.libreblock.gui.rendering.particle.ParticleProviders
import org.libreblock.gui.rendering.particle.ParticleWorld
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.post.EntityOutline
import org.libreblock.gui.rendering.skeletal.instance.AnimationManager
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.instance.TransformInstance
import org.libreblock.gui.rendering.sky.SkyGeometry
import org.libreblock.gui.rendering.sky.clouds.CloudGrid
import org.libreblock.gui.rendering.sky.clouds.CloudRenderer
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import org.libreblock.input.controls.MouseTurn
import org.libreblock.input.controls.ScrollInput
import org.libreblock.input.interaction.InteractionMath
import org.libreblock.physics.ItemUsing
import org.libreblock.physics.parts.AutoJumpPhysics
import org.libreblock.physics.parts.CollisionMovementPhysics
import org.libreblock.physics.parts.InsideBlocksPhysics
import org.libreblock.physics.parts.OutOfBlockPusher
import org.libreblock.physics.parts.climbing.ClimbingPhysics
import org.libreblock.physics.parts.elytra.ElytraPhysics
import org.libreblock.physics.parts.input.InputPhysics
import org.libreblock.physics.submersion.FluidUpdate

/** The code that only a world uses: loaded ahead of the first frames of a join, which it made up to 40 ms longer when they loaded it themselves. */
object PlayCode {
    val classes: List<Class<*>> = listOf(
        ContainerGUIManager::class.java, ContainerScreen::class.java, CreativeScreen::class.java, EditScreens::class.java, SignEditScreen::class.java,
        BookViewScreen::class.java, LecternScreen::class.java, RespawnMenu::class.java, TerrainScreen::class.java, CreditsRollScreen::class.java,
        DialogScreens::class.java, WaitingScreen::class.java, AdvancementsScreen::class.java, GameModeSwitcherScreen::class.java,
        WorldOptionsScreen::class.java, TutorialHost::class.java, Tutorial::class.java, CameraInput::class.java, InteractionManagerKeys::class.java,
        InteractionMath::class.java, MouseTurn::class.java, ScrollInput::class.java, TargetHandler::class.java, BlockTarget::class.java,
        FogCalculator::class.java, ChunkFade::class.java, ChunkUpdatePriority::class.java, SectionCompileQueue::class.java, MovingBlockMesh::class.java,
        PendingLightLayers::class.java, AmbientDisplay::class.java, BlockEmitters::class.java, LevelEventHandler::class.java, ParticleProviders::class.java,
        FluidUpdate::class.java, PlayerSlots::class.java, PlayerInventoryScreen::class.java, DebugOptionsScreen::class.java,
        EnvironmentAttributeOptionsScreen::class.java, DialogScreen::class.java, ToastSpec::class.java, ToastsElement::class.java,
        ScreenInterruption::class.java, ItemTooltipGenerator::class.java, ChatLayout::class.java, FogManager::class.java, FogInput::class.java,
        FogResult::class.java, AccessibilityEffects::class.java, EntityAngles::class.java, MissTarget::class.java, SkyGeometry::class.java,
        WorldBorderWall::class.java, FirstPersonMapLayout::class.java, HandFog::class.java, HandTransforms::class.java, UseAnimations::class.java,
        SectionSelection::class.java, SectionReach::class.java, SectionSnapshot::class.java, CloudRenderer::class.java, CloudGrid::class.java,
        AmbientEmit::class.java, CodecParticleData::class.java, ParticleConsumer::class.java, ParticleLayers::class.java, ParticleLight::class.java,
        ParticleMath::class.java, ParticleWorld::class.java, SoundAttenuation::class.java, TickableSoundInstance::class.java, BiomeLoopSound::class.java,
        ResolvedSound::class.java, EntityEffects::class.java, EntityAttachments::class.java, PlayerTextures::class.java, ProjectileMotion::class.java,
        AttributeOperations::class.java, FluidFlow::class.java, FluidStates::class.java, FluidLeaveHandler::class.java, CollisionShape::class.java,
        ParticleCollisionContext::class.java, ItemUsing::class.java, AutoJumpPhysics::class.java, CollisionMovementPhysics::class.java,
        InsideBlocksPhysics::class.java, OutOfBlockPusher::class.java, ClimbingPhysics::class.java, ElytraPhysics::class.java, InputPhysics::class.java,
        EntityLight::class.java, HumanoidAnimation::class.java, CreatureAnimation::class.java, QuadrupedAnimation::class.java, PoseCache::class.java,
        HeldItems::class.java, MobItems::class.java, PlayerModel::class.java, EntityOutline::class.java, BlockFeature::class.java,
        BlockEntityRenderGate::class.java, EntityItemOwner::class.java, GlintKind::class.java, ItemBounds::class.java, ItemRenderState::class.java,
        ItemResolveContext::class.java, ItemStackComponents::class.java, ItemStackDrawer::class.java, SortedItemMesh::class.java,
        GlintVertexConsumer::class.java, AnimationManager::class.java, SkeletalInstance::class.java, TransformInstance::class.java,
    )

    /**
     * On any thread but the render thread; an error goes to [failed] and is left to whoever uses the class.
     * Loads and links the classes but does not initialize them: two threads that do so in a different order can block each other for ever.
     * The two tables refer to nothing that refers back to them.
     */
    fun load(classes: List<Class<*>> = this.classes, failed: (Throwable) -> Unit = {}) {
        for (type in classes) {
            attempt(failed) { type.link() }
            attempt(failed) { type.declaredClasses.forEach { it.link() } }
        }
        attempt(failed) { BlockEmitters.load() }
        attempt(failed) { ParticleProviders.load() }
    }

    private inline fun attempt(failed: (Throwable) -> Unit, action: () -> Unit) = try {
        action()
    } catch (error: Throwable) {
        failed(error)
    }

    /** Reading the methods of a class links it */
    private fun Class<*>.link() {
        declaredMethods
    }
}
