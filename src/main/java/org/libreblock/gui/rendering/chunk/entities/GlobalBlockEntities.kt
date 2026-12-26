/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.block.BlockEntityRenderGate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeaconBlockEntityRenderer
import java.util.concurrent.ConcurrentHashMap

/** The level-wide set of block entities drawn off screen (block/entities, Render gate): they need only their distance test, whatever the camera sees. */
class GlobalBlockEntities(private val renderer: ChunkRenderer) {
    private val world = renderer.world
    private val touched: MutableSet<SectionPosition> = ConcurrentHashMap.newKeySet()
    private val renderers = HashMap<BlockPosition, BlockEntityRenderer>()

    val isEmpty get() = renderers.isEmpty()

    operator fun contains(position: BlockPosition) = position in renderers

    /** A section whose block entities may have changed. */
    fun touch(position: SectionPosition) {
        touched += position
    }

    /** Render thread: drops the entities that left the level and takes in those of the touched sections. */
    fun update() {
        if (renderers.isNotEmpty()) renderers.values.removeIf { stale -> (world.getBlockEntityOrNull(stale.entity.position) !== stale.entity).also { if (it) stale.unload() } }
        if (touched.isEmpty()) return
        val iterator = touched.iterator()
        while (iterator.hasNext()) {
            val position = iterator.next()
            iterator.remove()
            scan(position)
        }
    }

    private fun scan(position: SectionPosition) {
        val entities = world.chunks[position.chunkPosition]?.get(position.y)?.entities ?: return
        entities.forEach { _, entity ->
            if (!BlockEntityRenderGate.offScreen(entity) || renderers[entity.position]?.entity === entity) return@forEach
            renderers.remove(entity.position)?.unload()
            val created = BlockEntityRenderers.create(entity, renderer.context) ?: return@forEach
            created.load()
            renderers[entity.position] = created
        }
    }

    /** Render thread: unloads every renderer once the chunk renderer is unloaded. */
    fun close() {
        touched.clear()
        renderers.values.forEach { it.unload() }
        renderers.clear()
    }

    fun draw(camera: Vec3d, renderDistance: Int) {
        if (renderers.isEmpty()) return
        val system = BlockEntityRenderSystem.of(renderer.context)
        for (draw in renderers.values) {
            if (!BlockEntityRenderGate.passes(draw.entity, camera, renderDistance)) continue
            if (draw is BeaconBlockEntityRenderer) {
                draw.submit(system)
            } else {
                system.beacons.flush()
                draw.draw()
            }
        }
        system.beacons.flush()
    }
}
