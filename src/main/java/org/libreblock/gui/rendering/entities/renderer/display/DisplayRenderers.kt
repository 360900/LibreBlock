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


package org.libreblock.gui.rendering.entities.renderer.display

import org.libreblock.data.registries.shapes.aabb.AABB
import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.entities.entities.display.BlockDisplayEntity
import org.libreblock.data.entities.entities.display.DisplayEntity
import org.libreblock.data.entities.entities.display.DisplayState
import org.libreblock.data.entities.entities.display.ItemDisplayEntity
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.protocol.network.session.play.tick.TickTimer
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Behavior 86: a display entity, drawn only with a render state, rotated by its billboard and its interpolated transformation. */
abstract class DisplayRenderer<E : DisplayEntity>(renderer: EntitiesRenderer, entity: E) : EntityRenderer<E>(renderer, entity) {
    private var partial = 0.0f

    /** The state shown this frame, null without a render state. */
    var state: DisplayState? = null
        private set
    var progress = 1.0f
        private set

    /** The camera-relative matrix of the inner content: position, billboard, then the interpolated transformation. */
    var content = MMat4f()
        private set

    override val shadowRadius get() = state?.shadowRadius ?: 0.0f

    /** other/gaps-14 statements 1.1 and 18: no name tag or score line without a render state. */
    override val showsName get() = state != null
    override val cullingExempt get() = entity.cullingWidth == 0.0f || entity.cullingHeight == 0.0f

    /** The culling width centred on X and Z and the culling height upward, at the interpolated position (rendering/entity-models 86). */
    override fun cullingBox(partial: Float): AABB {
        val position = interpolatedPosition(partial)
        val half = entity.cullingWidth / 2.0
        return AABB(position.x - half, position.y, position.z - half, position.x + half, position.y + entity.cullingHeight, position.z + half)
    }

    override fun cullingVisible(partial: Float, frustum: FrustumCulling) = VisibilityManager.visible(frustum, cullingBox(partial), entity.physics.position)
    override val shadowStrength get() = state?.shadowStrength ?: 0.0f

    override fun update(time: ValueTimeMark, delta: Duration) {
        partial = ((time - entity.lastTickTime) / TickTimer.GAME.interval).toFloat().coerceIn(0.0f, 1.0f)
        super.update(time, delta)
    }

    override fun updateMatrix(delta: Duration) {
        super.updateMatrix(delta)
        progress = entity.interpolation.progress(entity.age, partial)
        val state = entity.interpolation.shown(progress)
        this.state = state
        if (state != null) {
            val rotation = entity.renderInfo.rotation
            val camera = renderer.context.camera.view.view.rotation
            val angles = DisplayRenderLogic.billboard(DisplayRenderLogic.Billboard.of(entity.billboard), rotation.yaw, rotation.pitch, camera.yaw, camera.pitch)
            content = MMat4f(matrix).apply {
                DisplayRenderLogic.billboard(this, angles)
                DisplayRenderLogic.transformation(this, state.transformation)
            }
        }
        updateContent(state)
    }

    /** Updates the inner content for [state], hiding it when null. */
    protected abstract fun updateContent(state: DisplayState?)

    override fun getCurrentLight(): LightLevel = EntityLight.display(entity.brightness, state != null) ?: super.getCurrentLight()

    class Factory<E : DisplayEntity>(override val identifier: ResourceLocation, val builder: (EntitiesRenderer, E) -> DisplayRenderer<E>) : RegisteredEntityModelFactory<E> {
        override fun create(renderer: EntitiesRenderer, entity: E) = builder(renderer, entity)
    }
}

/** Behavior 88: the block model of the block display, with no overlay. */
class BlockDisplayRenderer(renderer: EntitiesRenderer, entity: BlockDisplayEntity) : DisplayRenderer<BlockDisplayEntity>(renderer, entity) {
    val block = BlockFeature(this, null).register()
    override val showsName get() = state != null && block.enabled

    override fun updateContent(state: DisplayState?) {
        val carried = entity.shownBlockState
        block.enabled = state != null && carried != null && (carried.block.model != null || carried.model != null ||
            BlockStateForms.form(carried) != null || BlockStateForms.endCube(carried) != null)
        block.state = carried
        block.transform = content
    }

    companion object {
        val FACTORY = Factory(BlockDisplayEntity.identifier, ::BlockDisplayRenderer)
    }
}

/** Behavior 88: the item of the item display at its stored display context, turned 180 degrees around Y, with no overlay. */
class ItemDisplayRenderer(renderer: EntitiesRenderer, entity: ItemDisplayEntity) : DisplayRenderer<ItemDisplayEntity>(renderer, entity) {
    val item = ItemFeature(this, null, null, many = false).register()
    override val showsName get() = state != null && item.hasLayers

    override fun updateContent(state: DisplayState?) {
        item.enabled = state != null
        item.stack = entity.shownItem?.takeIf { it.count > 0 }
        item.display = DisplayRenderLogic.context(entity.shownDisplayContext)
        item.transform = MMat4f(content).apply { DisplayRenderLogic.itemTurn(this) }
    }

    companion object {
        val FACTORY = Factory(ItemDisplayEntity.identifier, ::ItemDisplayRenderer)
    }
}

/** Behavior 89: the text display. */
class TextDisplayRenderer(renderer: EntitiesRenderer, entity: TextDisplayEntity) : DisplayRenderer<TextDisplayEntity>(renderer, entity) {
    val text = TextDisplayFeature(this).register()
    override val showsName get() = state != null && text.enabled

    override fun updateContent(state: DisplayState?) {
        val message = entity.shownText
        text.enabled = state != null && message != null
        if (state == null || message == null) return
        val chat = renderer.session.profiles.gui.chat
        val flags = entity.shownFlags
        text.set(message, entity.shownLineWidth, flags, DisplayRenderLogic.background(flags, state.background, chat.backgroundForChatOnly, chat.textBackgroundOpacity), DisplayRenderLogic.textAlpha(state.textOpacity))
        text.transform = MMat4f(content).apply { DisplayRenderLogic.textPose(this) }
    }

    companion object {
        val FACTORY = Factory(TextDisplayEntity.identifier, ::TextDisplayRenderer)
    }
}
