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

package org.libreblock.data.world.chunk.manager

import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition

/** Per-frame record of loaded/removed columns and section emptiness transitions handed to the renderer; [generation] changes with every new world. */
class ChunkLoadingRecord(val generation: Int = 0) {
    val columnsAdded: MutableSet<ChunkPosition> = HashSet()
    val columnsRemoved: MutableSet<ChunkPosition> = HashSet()
    val sectionsEmpty: MutableSet<SectionPosition> = HashSet()
    val sectionsNonEmpty: MutableSet<SectionPosition> = HashSet()

    fun isEmpty() = columnsAdded.isEmpty() && columnsRemoved.isEmpty() && sectionsEmpty.isEmpty() && sectionsNonEmpty.isEmpty()

    fun onColumnAdded(position: ChunkPosition) {
        columnsRemoved -= position
        columnsAdded += position
    }

    fun onColumnRemoved(position: ChunkPosition) {
        columnsAdded -= position
        columnsRemoved += position
    }

    fun onSectionEmptiness(position: SectionPosition, empty: Boolean) {
        if (empty) {
            sectionsNonEmpty -= position
            sectionsEmpty += position
        } else {
            sectionsEmpty -= position
            sectionsNonEmpty += position
        }
    }

    fun recordSections(chunk: Chunk) {
        val min = chunk.world.dimension.minSection
        val count = chunk.world.dimension.sections
        for (i in 0 until count) {
            val height = min + i
            val empty = (chunk[height]?.blocks?.count ?: 0) == 0
            onSectionEmptiness(SectionPosition.of(chunk.position, height), empty)
        }
    }

    fun recordAllSectionsEmpty(position: ChunkPosition, minSection: Int, sectionCount: Int) {
        for (i in 0 until sectionCount) {
            onSectionEmptiness(SectionPosition.of(position, minSection + i), true)
        }
    }
}
