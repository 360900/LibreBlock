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
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** A non-living entity drawn with code models; [submit] places the models from the camera-relative entity origin. */
abstract class ModelEntityRenderer<E : Entity>(renderer: EntitiesRenderer, entity: E) : EntityRenderer<E>(renderer, entity) {
    val opaque = ModelDrawFeature(this).register()
    val translucent = ModelDrawFeature(this, EntityLayer.Translucent).register()
    var partial = 0.0f
        private set
    var age = 0.0f
        private set
    var packedLight = LightLevel.MAX
        private set

    /** Submits the models of this frame; [base] is the camera-relative entity position. */
    protected abstract fun submit(base: MMat4f)

    /** Whether the invisible flag keeps [submit] from running. */
    protected open val hidesInvisible: Boolean get() = true

    override fun update(time: ValueTimeMark, delta: Duration) {
        super.update(time, delta)
        partial = TickTimer.GAME.since(time - entity.lastTickTime, entity.isFrozen)
        age = entity.age + partial
        packedLight = light
        if (!hidesInvisible || !entity.isInvisible) submit(MMat4f(matrix))
        opaque.commit()
        translucent.commit()
    }

    fun submit(name: ResourceLocation, definition: BlockEntityModel, pose: ModelPose?, matrix: MMat4f, tint: RGBColor = ChatColors.WHITE.rgb(), translucent: Boolean = false, light: LightLevel = packedLight, alpha: Float = 1.0f, mode: ModelDrawFeature.Mode = ModelDrawFeature.Mode.DRAW, glint: Int = 0, overlay: Int = OverlayTexture.NO_OVERLAY, dissolve: SkeletalInstance.TextureOverride? = null, scroll: Vec2f? = null, order: Int = 0, eyes: Boolean = false, emissive: Boolean = false) {
        val draw = ModelDrawFeature.Draw(name, definition, pose?.poses() ?: emptyMap(), MMat4f(matrix).unsafe, tint, light, alpha, mode, overlay, glint, dissolve = dissolve, scroll = scroll, order = order, eyes = eyes, emissive = emissive)
        val feature = if (translucent && !draw.separate) this.translucent else opaque
        feature.submit(draw)
    }
}
