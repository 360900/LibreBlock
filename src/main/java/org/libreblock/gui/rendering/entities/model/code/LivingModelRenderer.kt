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
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Animal
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs.isFlipped
import org.libreblock.gui.rendering.entities.renderer.living.LivingEntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance

/** A living entity drawn with code models: extraction, placement (behaviors 9 to 12) and base model submission. */
abstract class LivingModelRenderer<E : LivingEntity>(renderer: EntitiesRenderer, entity: E) : LivingEntityRenderer<E>(renderer, entity) {
    val opaque = ModelDrawFeature(this).register()
    val translucent = ModelDrawFeature(this, EntityLayer.Translucent).register()
    val state = LivingRenderState()

    /** The death fall angle of behavior 12. */
    open val flip get() = entity.deathFlipAngle

    /** Whether submitted models write to the entity outline buffer (a marker armor stand does not). */
    open val writesOutline get() = true

    /** The renderer's extra scale applied after the −1 flip. */
    protected open fun scale(matrix: MMat4f) = Unit

    /** The rotation chain of behavior 11, replaceable per renderer. */
    protected open fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) = EntityRenderLogic.rotations(matrix, placement)

    /** A render offset in blocks applied before the placement, such as the crouching player's drop. */
    protected open fun offset(state: LivingRenderState, matrix: MMat4f) = Unit

    /** Behavior 9: fully frozen, or a renderer's own shaking condition. */
    protected open fun isShaking() = entity.ticksFrozen >= LivingRenderState.FREEZE_TICKS

    /** Submits the models of this frame. */
    protected abstract fun submit(state: LivingRenderState, base: MMat4f)

    /** The factor an animal is drawn with about its feet, besides its scale attribute and age. The riders of a happy ghast would hover or sink visibly. */
    private fun size(): Float {
        if (entity !is Animal || entity is HappyGhast || portrait != null || !renderer.profile.animal.randomScale) return 1.0f
        if (animalSize.isNaN()) animalSize = AnimalSize.of(entity.uuid ?: return 1.0f)
        return animalSize
    }

    /** Kept, as an entity loses its uuid some frames before it is no longer drawn. */
    private var animalSize = Float.NaN

    /** Renderer-specific changes to the freshly extracted [state]. */
    protected open fun extract(state: LivingRenderState) = Unit

    protected val renderRotation get() = if (portrait != null) entity.physics.rotation else info.rotation

    override fun submitModels() {
        val partial = if (portrait != null) 1.0f else info.partial()
        val session = renderer.context.requireSession()
        state.extract(
            entity, partial, entity.walk.position(partial), entity.walk.speed(partial), entity.isFlipped(),
            localSpectator = session.player.gamemode == Gamemodes.SPECTATOR,
            outlinesKeyHeld = renderer.context.input.bindings.isDown(BindingsManager.SPECTATOR_OUTLINES),
            invisible = isInvisible,
            rotation = renderRotation,
        )
        extract(state)
        portrait?.let { state.portrait(it) }
        state.light = light
        state.shaking = isShaking()
        state.ghost = state.invisible && isVisibleTo(session.player)
        val placement = state.placement(flip)
        val base = MMat4f(matrix).apply { size().let { if (it != 1.0f) scaleAssign(it) }; offset(state, this); this *= EntityRenderLogic.placement(placement, { rotations(it, placement) }, ::scale) }
        submit(state, base)
        opaque.commit()
        translucent.commit()
    }

    /**
     * Behavior 14: submits the base model; ghost entities draw translucent at alpha 38 (colour 654311423), and an entity invisible to the
     * local player draws nothing but still submits its outline while it appears glowing.
     */
    fun submitBase(name: ResourceLocation, definition: BlockEntityModel, pose: ModelPose?, matrix: MMat4f, tint: RGBColor = ChatColors.WHITE.rgb(), translucent: Boolean = false, light: LightLevel = state.light, order: Int = 0, culled: Boolean = false) {
        when (EntityRenderLogic.baseMode(state.invisible, state.ghost, state.glowing)) {
            null -> return
            ModelDrawFeature.Mode.OUTLINE -> submit(name, definition, pose, matrix, tint, false, light, mode = ModelDrawFeature.Mode.OUTLINE, order = order)
            else -> submit(name, definition, pose, matrix, tint, translucent || state.ghost, light, if (state.ghost) GHOST_ALPHA else 1.0f, overlay = packedOverlay, order = order, culled = culled || state.ghost)
        }
    }

    /**
     * Submits a model; without an explicit [tint] it is the base model in white with the living [overlay] of behavior 13, an explicit tint
     * draws without overlay unless one is given, such as the hurt row of a coloured cutout copy ([layerOverlay]).
     */
    fun submit(
        name: ResourceLocation, definition: BlockEntityModel, pose: ModelPose?, matrix: MMat4f, tint: RGBColor? = null, translucent: Boolean = state.ghost, light: LightLevel = state.light, alpha: Float = 1.0f, mode: ModelDrawFeature.Mode = ModelDrawFeature.Mode.DRAW, overlay: Int = if (tint == null) packedOverlay else OverlayTexture.NO_OVERLAY,
        glint: Int = 0, texture: SkeletalInstance.TextureOverride? = null, decal: Boolean = false, outline: Boolean = writesOutline, swirl: Vec2f? = null, scroll: Vec2f? = null, order: Int = 0, eyes: Boolean = false, emissive: Boolean = false, culled: Boolean = false,
    ) {
        val draw = ModelDrawFeature.Draw(name, definition, pose?.poses() ?: emptyMap(), MMat4f(matrix).unsafe, tint ?: ChatColors.WHITE.rgb(), light, alpha, mode, overlay, glint, texture, decal, outline, swirl = swirl, scroll = scroll, order = order, eyes = eyes, emissive = emissive, culled = culled)
        val feature = if (translucent && !draw.separate) this.translucent else opaque
        feature.submit(draw)
    }

    /** The energy swirl translation of [model] by the texture offset ([u], [v]) in the coordinates of its layer, which the texture may fill only partly. */
    fun swirl(model: EntityModels.Textured, u: Float, v: Float) = ModelDrawFeature.offset(renderer.context, model, u, v)

    /** Invisible living entities still run: their layers and outline decide for themselves (behaviors 14 and 15, edge case 10). */
    override fun isHidden() = false

    companion object {
        val GHOST_ALPHA = (EntityRenderLogic.INVISIBLE_TINT ushr 24) / 255.0f
    }
}
