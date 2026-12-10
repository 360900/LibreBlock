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

import de.bixilon.kutil.bit.set.ArrayBitSet
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer

class BlockEntityCacheState {
    val entities: Array<BlockEntityRenderer?> = arrayOfNulls(ChunkSize.BLOCKS_PER_SECTION)
    /** The block state each renderer was created for; a block entity keeps its object when only its state changes. */
    val states: Array<BlockState?> = arrayOfNulls(ChunkSize.BLOCKS_PER_SECTION)
    val usage = ArrayBitSet(ChunkSize.BLOCKS_PER_SECTION)
    var count = 0


    fun store(position: InSectionPosition, renderer: BlockEntityRenderer?) {
        entities[position.index] = renderer
        states[position.index] = renderer?.entity?.state
        if (renderer != null) {
            usage[position.index] = true

            count++
        } else {
            count--
        }
    }

    inline fun forEach(consumer: (renderer: BlockEntityRenderer) -> Unit) {
        if (count == 0) return

        var left = count
        for (index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            val renderer = entities[index] ?: continue

            consumer.invoke(renderer)
            if (--left == 0) break
        }
    }

    fun drop() = forEach(BlockEntityRenderer::drop)
    fun unload() = forEach(BlockEntityRenderer::unload)
}
