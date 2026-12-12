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

package org.libreblock.gui.rendering.chunk.mesh.cache

import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderers

class ChunkMeshCache(
    val context: RenderContext,
    val references: BlockEntityReferences = BlockEntityReferences(context),
) {
    private var entities: BlockEntityCacheState? = null

    val isEmpty get() = entities == null

    fun createEntity(position: InSectionPosition, entity: BlockEntity): BlockEntityRenderer? {
        var renderer: BlockEntityRenderer? = null
        var entities = this.entities
        if (entities == null) {
            // no cache yet
            renderer = BlockEntityRenderers.create(entity, context) ?: return null
            entities = BlockEntityCacheState()
            this.entities = entities
            entities.store(position, renderer)
            references.retain(renderer)
        }
        renderer = renderer ?: entities.entities[position.index]

        if (renderer == null) {
            // cached version is empty (or already created when cache was empty
            renderer = BlockEntityRenderers.create(entity, context) ?: return null
            entities.store(position, renderer)
            references.retain(renderer)
        } else {
            if (renderer.entity !== entity || entities.states[position.index] !== entity.state) {
                references.release(renderer)
                entities.store(position, null)

                renderer = BlockEntityRenderers.create(entity, context) ?: return null
                entities.store(position, renderer)
                references.retain(renderer)
            }

            entities.usage[position.index] = true
        }

        return renderer
    }

    fun unmark() {
        entities?.usage?.clear()
    }

    fun cleanup() {
        val entities = entities ?: return

        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            val entity = entities.entities[index] ?: continue
            if (entities.usage[index]) continue

            entities.entities[index] = null
            references.release(entity)

            if (--entities.count == 0) break
        }
        if (entities.count == 0) {
            this.entities = null
        }
    }

    fun unload() {
        entities?.forEach { references.release(it) }
        entities = null
    }

    fun drop() {
        entities?.forEach { references.release(it, true) }
        entities = null
    }
}
