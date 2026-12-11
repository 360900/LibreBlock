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
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.feature.DrawableEntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.OutlinedFeature
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder.Companion.BASE_BIT
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder.Companion.EARS_BIT
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates

/** The avatar body drawn with the dynamic skin and cape (rendering/entity-models behaviors 30 to 33, rendering/skins-capes section 5); translucent. */
class PlayerModel(
    renderer: AvatarRenderer<*>,
    model: BakedSkeletalModel,
    val type: SkinModel,
    private val definition: BlockEntityModel,
) : DrawableEntityRenderFeature(renderer), OutlinedFeature {
    private val avatar = renderer
    private val shader = renderer.renderer.features.player.shader
    private val manager = renderer.renderer.context.skeletal
    private val instance = model.createInstance(renderer.renderer.context)
    override val layer get() = EntityLayer.Translucent

    /** The skin parts plus the base and ears render bits, with hidden layers removed. */
    var mask = 0x00

    @Volatile
    private var frame: Frame? = null

    private class Frame(val poses: PoseMap, val matrix: Mat4f, val tint: RGBColor, val mask: Int)

    fun set(poses: PoseMap?, matrix: Mat4f, tint: RGBColor) {
        frame = poses?.let { Frame(it, matrix, tint, mask) }
    }

    override fun isVisible() = super.isVisible() && frame != null

    override val outlineInstances get() = if (frame != null) listOf(instance) else emptyList()

    override fun prepare() {
        if (instance.state == SkeletalModelStates.PREPARING) instance.load()
    }

    override fun draw() {
        val frame = this.frame ?: return
        val skin = avatar.skin
        val debug = avatar.renderer.context.textures.debugTexture.shaderId
        instance.matrix.set(frame.matrix)
        instance.updateModel(definition, frame.poses)
        manager.context.system.reset(faceCulling = false, blending = true)
        shader.use()
        shader.texture = skin?.texture?.shaderId ?: debug
        shader.cape = skin?.cape?.shaderId ?: debug
        shader.tint = frame.tint
        shader.skinParts = frame.mask
        manager.context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }
        manager.upload(instance)
        instance.model.mesh.draw()
    }

    override fun unload() {
        super.unload()
        if (instance.state == SkeletalModelStates.PREPARING) instance.drop() else if (instance.state == SkeletalModelStates.LOADED) instance.unload()
    }

    companion object {

        /** The shown render parts: a spectator only shows its head and hat; the cape needs a cape texture, visibility and no wings layer; the ears need visibility. */
        fun mask(skinParts: Int, spectator: Boolean, invisible: Boolean, cape: Boolean, layers: Set<String>, ears: Boolean): Int {
            if (spectator) return skinParts and SkinParts.HAT.bitmask
            var mask = skinParts or BASE_BIT
            if (invisible || !cape || EquipmentLayers.WINGS in layers) mask = mask and SkinParts.CAPE.bitmask.inv()
            if (ears && !invisible) mask = mask or EARS_BIT
            return mask
        }
    }
}
