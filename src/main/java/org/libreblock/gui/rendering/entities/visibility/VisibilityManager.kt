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
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.view.ViewDistanceChangeEvent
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
    private var renderDistance = 0
    private var viewScale = 1.0
    private var eyePosition = renderer.session.camera.entity.physics.positionInfo.eyePosition

    fun init() {
        renderer.context.events.listen<VisibilityGraphChangeEvent> { invalidate() }
        renderer.context.events.listen<ViewDistanceChangeEvent> { updateViewDistance(server = it.viewDistance) }
        renderer.profile.general::renderDistance.observe(this, true) { updateViewDistance(entity = it) }
    }

    private fun updateViewDistance(entity: Int = renderer.profile.general.renderDistance, server: Int = renderer.session.world.view.serverViewDistance) {
        var distance = if (entity < 0) (server - 1) else entity
        distance *= ChunkSize.SECTION_LENGTH
        this.renderDistance = distance * distance // length^2
        this.viewScale = viewScale(entity, server)
        invalidate()
    }

    private fun invalidate() {
        invalid = true // TODO: Use
    }

    fun update() {
        eyePosition = renderer.session.camera.entity.physics.positionInfo.eyePosition
    }

    fun getVisibilityLevel(renderer: EntityRenderer<*>): EntityVisibilityLevels {
        val distance = Vec3iUtil.distance2(renderer.entity.physics.positionInfo.eyePosition, eyePosition).toDouble()
        if (distance >= renderDistance) return EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE

        val entity = renderer.entity
        if (!entity.rendersAt(Vec3dUtil.distance2(entity.physics.position, this.renderer.session.camera.entity.renderInfo.eyePosition), viewScale)) return EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE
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

        /** Entity view scale of ui/options-video at entity distance scaling 1. */
        fun viewScale(client: Int, server: Int): Double {
            val effective = if (client < 0) server else if (server > 0) minOf(client, server) else client
            return (effective / 8.0).coerceIn(1.0, 2.5)
        }
    }
}
