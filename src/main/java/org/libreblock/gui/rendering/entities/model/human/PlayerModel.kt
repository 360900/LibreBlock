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


package org.libreblock.gui.rendering.entities.model.human

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.DrawableEntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.OutlinedFeature
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMesh
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder.Companion.BASE_BIT
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder.Companion.EARS_BIT
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder.Companion.WINGS_BIT
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture

/** The avatar body drawn with the dynamic skin and cape (rendering/entity-models behaviors 30 to 33, rendering/skins-capes section 5); translucent. */
class PlayerModel(
    renderer: AvatarRenderer<*>,
    model: BakedSkeletalModel,
    val type: SkinModel,
    val definition: BlockEntityModel,
) : DrawableEntityRenderFeature(renderer), OutlinedFeature {
    private val avatar = renderer
    private val shader = renderer.renderer.features.player.shader
    private val manager = renderer.renderer.context.skeletal
    private val instance = model.createInstance(renderer.renderer.context)
    override val layer get() = EntityLayer.Translucent

    /** The skin parts plus the base and ears render bits, with hidden layers removed. */
    var mask = 0x00

    /** This frame's pose, or null when nothing is drawn. */
    @Volatile
    var frame: Frame? = null
        private set

    class Frame(val poses: PoseMap, val matrix: Mat4f, val tint: RGBColor, val overlay: Int, val mask: Int, val outline: Boolean, val wings: DynamicTexture?, val glint: Int = 0, val alpha: Float = 1.0f) {
        /** The wings layer does not follow the body's visibility: beside a ghost or without a drawn body it has its own full pass. */
        val passes: List<Pass> = passes(mask, outline, alpha)
    }

    /** One draw of the render parts in [mask], or only of the [wings]. */
    class Pass(val mask: Int, val settings: RenderSettings, val alpha: Float = 1.0f, val wings: Boolean = false)

    /**
     * Sets this frame's pose, lit by [tint] and mixed with the packed [overlay]; an [outline] frame draws no body and only gives its glowing
     * outline; [wings] textures the elytra, drawn with the inline [glint] of its equipment layer; an [alpha] below 1 draws the translucent ghost
     * with back faces culled, 0 no body.
     */
    fun set(poses: PoseMap?, matrix: Mat4f, tint: RGBColor, overlay: Int = OverlayTexture.NO_OVERLAY, outline: Boolean = false, wings: DynamicTexture? = null, glint: Int = 0, alpha: Float = 1.0f) {
        frame = poses?.let { Frame(it, matrix, tint, overlay, mask, outline, wings, glint, alpha) }
    }

    override fun isVisible() = super.isVisible() && frame != null

    override val outlineInstances get() = frame?.takeIf { it.alpha > 0.0f }?.let { listOf(OutlinedFeature.Outline(instance, faceCulling = it.alpha < 1.0f, avatar = it.avatar())) } ?: emptyList()

    private fun Frame.avatar(): OutlinedFeature.Avatar {
        val skin = avatar.skin
        val debug = avatar.renderer.context.textures.debugTexture.shaderId
        return OutlinedFeature.Avatar(mask, skin?.texture?.shaderId ?: debug, (wings ?: skin?.cape)?.shaderId ?: debug)
    }

    private var posed: Frame? = null

    private fun pose(frame: Frame) {
        if (posed === frame) return
        instance.matrix.set(frame.matrix)
        instance.updateModel(definition, frame.poses)
        posed = frame
    }

    override fun compute() {
        frame?.let(::pose)
    }

    override fun prepare() {
        if (instance.state == SkeletalModelStates.PREPARING) instance.load()
    }

    override fun draw() {
        val frame = this.frame ?: return
        val textures = frame.avatar()
        pose(frame)
        val passes = frame.passes
        if (passes.isEmpty()) return
        if (drawPack(frame, passes, textures)) return
        shader.use()
        shader.texture = textures.skin
        shader.cape = textures.cape
        shader.tint = frame.tint
        shader.overlay = OverlayTexture.color(frame.overlay)
        shader.wingsGlint = frame.glint
        manager.context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }
        manager.upload(instance)
        val mesh = instance.model.mesh
        for (pass in passes) {
            manager.context.system.set(pass.settings)
            shader.alpha = pass.alpha
            shader.skinParts = pass.mask
            if (mesh is PlayerMesh && pass.wings) {
                mesh.drawLayers()
                continue
            }
            if (pass.mask and EARS_BIT == 0 || mesh !is PlayerMesh) {
                mesh.draw()
                continue
            }
            mesh.drawBody()
            manager.context.system.set(ears(pass.settings))
            mesh.drawEars()
            manager.context.system.set(pass.settings)
            mesh.drawLayers()
        }
    }

    /** With the shaders of a resource pack, each part as the kind of model it is; false without such a pack */
    private fun drawPack(frame: Frame, passes: List<Pass>, textures: OutlinedFeature.Avatar): Boolean {
        val context = manager.context
        val models = context.packModels ?: return false
        val mesh = instance.model.mesh
        models.begin()
        for (pass in passes) {
            val ghost = pass.settings === GHOST
            fun add(kind: PackModels.PlayerPart, texture: Int, overlay: Int, settings: RenderSettings, glint: Int = 0, part: (Int) -> Boolean) =
                models.player(
                    mesh, instance.transform, null, texture, renderer.light.index, PackModels.tint(ChatColors.WHITE.rgb(), pass.alpha), overlay, kind, ghost, settings,
                    glint,
                ) { part(it) && PlayerModelMeshBuilder.shown(it, pass.mask) }

            if (!pass.wings) {
                if (!add(PackModels.PlayerPart.BODY, textures.skin, frame.overlay, pass.settings) { it != PlayerModelMeshBuilder.EARS && !PlayerModelMeshBuilder.cape(it) }) return false
                if (pass.mask and EARS_BIT != 0 && !add(PackModels.PlayerPart.EARS, textures.skin, frame.overlay, ears(pass.settings)) { it == PlayerModelMeshBuilder.EARS }) return false
            }
            val layers = if (ghost || models.staged) pass.settings else LAYERS
            if (!add(PackModels.PlayerPart.CAPE, textures.cape, OverlayTexture.NO_OVERLAY, layers) { PlayerModelMeshBuilder.cape(it) && it != PlayerModelMeshBuilder.WINGS }) return false
            if (!add(PackModels.PlayerPart.WINGS, textures.cape, OverlayTexture.NO_OVERLAY, layers, frame.glint) { it == PlayerModelMeshBuilder.WINGS }) return false
        }
        return models.flush()
    }

    override fun unload() {
        super.unload()
        if (instance.state == SkeletalModelStates.PREPARING) instance.drop() else if (instance.state == SkeletalModelStates.LOADED) instance.unload()
    }

    companion object {
        /** Behavior 14: the ghost body uses the entity translucent cull pipeline (rendering/shaders-core, translucent blend, culling on). */
        val GHOST = DefaultSettings.TRANSLUCENT.copy(faceCulling = true)

        /** The body pipeline: blended without culling. */
        val BODY = DefaultSettings.TRANSLUCENT.copy(faceCulling = false)

        /** The cape and the elytra have no blending of their own */
        private val LAYERS = DefaultSettings.OPAQUE.copy(faceCulling = false)

        /** The extra ears, drawn after the body and before the cape in the entity solid pipeline: no blending, culling on. */
        val EARS = DefaultSettings.OPAQUE

        private fun passes(mask: Int, outline: Boolean, alpha: Float): List<Pass> {
            if (!outline && alpha >= 1.0f) return listOf(Pass(mask, BODY))
            val wings = mask and WINGS_BIT
            val passes = ArrayList<Pass>(2)
            if (!outline && alpha > 0.0f) passes += Pass(mask xor wings, GHOST, alpha)
            if (wings != 0) passes += Pass(wings, BODY, wings = true)
            return passes
        }

        /** The pipeline of the extra ears under the body's [settings]: solid, or the ghost pipeline on a translucent ghost body. */
        fun ears(settings: RenderSettings) = if (settings === GHOST) GHOST else EARS

        /**
         * The shown render parts: a spectator only shows its head and hat; the cape needs a cape texture, visibility and no wings layer; the ears
         * need visibility; [wings] shows the elytra drawn with the player's own elytra or cape texture.
         */
        fun mask(skinParts: Int, spectator: Boolean, invisible: Boolean, cape: Boolean, layers: Set<String>, ears: Boolean, wings: Boolean = false): Int {
            if (spectator) return skinParts and SkinParts.HAT.bitmask
            var mask = skinParts or BASE_BIT
            if (invisible || !cape || EquipmentLayers.WINGS in layers) mask = mask and SkinParts.CAPE.bitmask.inv()
            if (ears && !invisible) mask = mask or EARS_BIT
            if (wings) mask = mask or WINGS_BIT
            return mask
        }
    }
}
