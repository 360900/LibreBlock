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

package org.libreblock.gui.rendering.camera.occlusion

import de.bixilon.kutil.math.simple.IntMath.clamp
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.ChunkLocalBlockUpdate
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkUnloadUpdate
import org.libreblock.data.world.chunk.update.chunk.NeighbourSetUpdate
import org.libreblock.data.world.container.block.occlusion.SectionOcclusion
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.occlusion.OcclusionTracer.Companion.calculate
import org.libreblock.gui.rendering.events.VisibilityGraphChangeEvent
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen

/**
 * Handles visibility of objects
 *
 * Credit for occlusion culling:
 *  - https://github.com/stackotter/delta-client (with big thanks to @stackotter for ideas and explanation!)
 *  - https://tomcc.github.io/2014/08/31/visibility-1.html
 */
class WorldOcclusionManager(
    private val context: RenderContext,
    val camera: Camera,
) : Drawable {
    private val session = context.requireSession()
    private var invalid = true
    private var graph: OcclusionGraph? = null
    private var position = SectionPosition.EMPTY

    private var frustum = -1

    private var queue = false


    init {
        session.world::occlusion.observe(this) { invalid = true }

        context.environment.events.listen<WorldUpdateEvent> {
            // captured with occlusion update
            if (it.update is SingleBlockUpdate) return@listen
            if (it.update is ChunkLocalBlockUpdate) return@listen

            if (it.update !is NeighbourSetUpdate && it.update !is ChunkUnloadUpdate) {
                return@listen
            }
            invalid = true
        }
    }

    fun isAABBOccluded(aabb: AABB): Boolean {
        val graph = this.graph ?: return false

        val min = aabb.min.blockPosition.sectionPosition
        val max = aabb.max.blockPosition.sectionPosition

        for (y in min.y..max.y) {
            for (z in min.z..max.z) {
                for (x in min.x..max.x) {
                    if (graph.isOccluded(SectionPosition(x, y, z))) continue

                    return false
                }
            }
        }

        return true
    }

    fun isSectionOccluded(position: SectionPosition): Boolean {
        val graph = this.graph ?: return false
        return graph.isOccluded(position)
    }

    fun update(position: SectionPosition) {
        val dimension = context.requireSession().world.dimension
        this.position = position.with(y = position.y.clamp(dimension.minSection - 1, dimension.maxSection + 1)) // prevent unneeded tracing to chunks
        invalid = true
    }

    private fun workQueue(queue: Set<SectionOcclusion>) {
        if (queue.isEmpty()) return
        if (this.queue) return // already working on it

        this.queue = true
        context.runAsync(forcePool = true) {
            queue.calculate()
            this.queue = false
            invalid = true
        }
    }


    override fun draw() {
        val revision = camera.frustum.revision
        if (frustum != revision) {
            invalid = true
            this.frustum = revision
        }
        if (!RenderConstants.CPU_OCCLUSION_CULLING) {
            if (!invalid) return
            context.environment.events.fire(VisibilityGraphChangeEvent(context))
            invalid = false
            return
        }
        if (!invalid && graph != null) return


        val world = context.requireSession().world
        val chunk = world.chunks[this.position.chunkPosition] ?: return // TODO: optimize camera chunk retrieval
        val viewDistance = world.view.viewDistance

        val tracer = OcclusionTracer(this.position, world.dimension, camera, maxOf(2, viewDistance))
        this.graph = tracer.trace(chunk)
        invalid = false

        workQueue(tracer.queue)

        context.environment.events.fire(VisibilityGraphChangeEvent(context))
    }
}
