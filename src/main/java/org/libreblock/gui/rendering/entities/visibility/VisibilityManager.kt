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

package org.libreblock.gui.rendering.entities.visibility

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.view.ViewDistanceChangeEvent
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.events.VisibilityGraphChangeEvent
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.gui.rendering.util.vec.vec3.Vec3iUtil
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen

class VisibilityManager(val renderer: EntitiesRenderer) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private var invalid = false
    private val graph = renderer.context.camera.occlusion
    private val frustum = renderer.context.camera.frustum
    private var renderDistance = Double.MAX_VALUE
    private var viewScale = 1.0
    private var chunks: ChunkRenderer? = null
    private var eyePosition = renderer.session.camera.entity.physics.positionInfo.eyePosition

    fun init() {
        renderer.context.events.listen<VisibilityGraphChangeEvent> { invalidate() }
        renderer.context.events.listen<ViewDistanceChangeEvent> { updateViewDistance(server = it.viewDistance) }
        renderer.profile.general::renderDistance.observe(this, true) { updateViewDistance(entity = it) }
    }

    private fun updateViewDistance(entity: Int = renderer.profile.general.renderDistance, server: Int = renderer.session.world.view.viewDistance) {
        this.renderDistance = limit(entity)
        this.viewScale = viewScale(entity, server)
        invalidate()
    }

    private fun invalidate() {
        invalid = true // TODO: Use
    }

    fun update() {
        eyePosition = renderer.session.camera.entity.physics.positionInfo.eyePosition
    }

    /** Entities in a section that is still fading in are hidden, except outside of the build height */
    private fun isFading(y: Double, position: BlockPosition): Boolean {
        val dimension = renderer.session.world.dimension
        if (y < dimension.minY || y >= dimension.maxY + 1) return false
        val chunks = chunks ?: renderer.context.renderer[ChunkRenderer]?.also { chunks = it } ?: return false
        return chunks.getSectionVisibility(position) < ChunkFade.ENTITY_VISIBILITY
    }

    fun getVisibilityLevel(renderer: EntityRenderer<*>): EntityVisibilityLevels {
        val distance = Vec3iUtil.distance2(renderer.entity.physics.positionInfo.eyePosition, eyePosition).toDouble()
        if (distance >= renderDistance) return EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE

        val entity = renderer.entity
        if (!entity.rendersAt(Vec3dUtil.distance2(entity.physics.position, this.renderer.session.camera.entity.renderInfo.eyePosition), viewScale * GameOptionsManager.options.entityDistanceScaling.value)) return EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE
        if (isFading(entity.physics.position.y, entity.physics.positionInfo.position)) return EntityVisibilityLevels.OUT_OF_FRUSTUM
        val aabb = if (!renderer.isVisible()) entity.physics.aabb else entity.renderInfo.cameraAABB // cameraAABB is only updated if entity is visible

        return when {
            aabb == null -> EntityVisibilityLevels.VISIBLE // TODO: Undecidable...
            // TODO: renderer/features: renderOccluded -> occlusion culling is faster than frustum culling
            aabb !in frustum -> EntityVisibilityLevels.OUT_OF_FRUSTUM
            graph.isAABBOccluded(aabb) -> EntityVisibilityLevels.OCCLUDED
            else -> EntityVisibilityLevels.VISIBLE
        }
    }

    companion object {

        /** The squared block limit of the profile's own entity distance; none while it is automatic (below 0), then only the rule of ui/options-video applies. */
        fun limit(chunks: Int) = if (chunks < 0) Double.MAX_VALUE else (chunks * ChunkSize.SECTION_LENGTH).toDouble().let { it * it }

        /** Entity view scale of ui/options-video at entity distance scaling 1. */
        fun viewScale(client: Int, server: Int) = OptionsSpec.entityViewScale(if (client < 0) server else OptionsSpec.effectiveRenderDistance(client, server), 1.0)
    }
}
