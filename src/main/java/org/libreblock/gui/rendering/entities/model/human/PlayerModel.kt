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
import de.bixilon.kutil.observer.set.SetObserver.Companion.observeSet
import org.libreblock.data.entities.entities.player.SkinParts.Companion.pack
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.PoseMap
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.feature.DrawableEntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.OutlinedFeature
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates

/** The player body drawn with the dynamic skin (rendering/entity-models behaviors 30 to 32); translucent. */
class PlayerModel(
    renderer: PlayerRenderer<*>,
    model: BakedSkeletalModel,
    val type: SkinModel,
    private val definition: BlockEntityModel,
) : DrawableEntityRenderFeature(renderer), OutlinedFeature {
    private val shader = renderer.renderer.features.player.shader
    private val manager = renderer.renderer.context.skeletal
    private val instance = model.createInstance(renderer.renderer.context)
    override val layer get() = EntityLayer.Translucent
    var skinParts = 0xFF
        private set

    @Volatile
    private var frame: Frame? = null

    private class Frame(val poses: PoseMap, val matrix: Mat4f, val tint: RGBColor)

    init {
        renderer.entity::skinParts.observeSet(this, instant = true) { skinParts = renderer.entity.skinParts.pack() }
    }

    fun set(poses: PoseMap?, matrix: Mat4f, tint: RGBColor) {
        frame = poses?.let { Frame(it, matrix, tint) }
    }

    override fun isVisible() = super.isVisible() && frame != null

    override val outlineInstances get() = if (frame != null) listOf(instance) else emptyList()

    override fun prepare() {
        if (instance.state == SkeletalModelStates.PREPARING) instance.load()
    }

    override fun draw() {
        val frame = this.frame ?: return
        val renderer = this.renderer as PlayerRenderer<*>
        instance.matrix.set(frame.matrix)
        instance.updateModel(definition, frame.poses)
        manager.context.system.reset(faceCulling = false, blending = true)
        shader.use()
        shader.texture = renderer.skin?.shaderId ?: renderer.renderer.context.textures.debugTexture.shaderId
        shader.tint = frame.tint
        shader.skinParts = skinParts
        manager.upload(instance)
        instance.model.mesh.draw()
    }

    override fun unload() {
        super.unload()
        if (instance.state == SkeletalModelStates.PREPARING) instance.drop() else if (instance.state == SkeletalModelStates.LOADED) instance.unload()
    }
}
