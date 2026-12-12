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

package org.libreblock.data.world.chunk.light.section

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.SkySources
import org.libreblock.data.world.chunk.light.engine.LightRules
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.SectionHeight

/** A chunk's view of the world light engine: its sky source heights and the light of its S + 2 light sections. */
class ChunkLight(
    val chunk: Chunk,
) {
    private val minSection = chunk.world.dimension.minSection
    private val maxSection = chunk.world.dimension.maxSection
    val sources = SkySources(chunk)
    private val sections = Array(maxSection - minSection + 3) { SectionLight(chunk, minSection - 1 + it) }

    var enabled: Boolean
        get() = chunk.world.light.isLit(chunk.position.x, chunk.position.z)
        set(value) = chunk.world.light.setLit(chunk.position, value)

    val bottom get() = sections.first()
    val top get() = sections.last()

    /** Light of a light section, `null` outside the S + 2 light sections. */
    fun section(height: SectionHeight): SectionLight? = sections.getOrNull(height - minSection + 1)

    /** Block change in this chunk, spec `light/engine` 3.1 and 7.1; status, source height and checks change together between two engine runs. */
    fun onBlockChange(position: InChunkPosition, wasEmpty: Boolean, empty: Boolean, previous: BlockState?, next: BlockState?) {
        val engine = chunk.world.light
        val x = chunk.position.x * 16 + position.x
        val z = chunk.position.z * 16 + position.z
        synchronized(engine) {
            if (wasEmpty != empty) engine.setEmpty(chunk.position.x, position.sectionHeight, chunk.position.z, empty)
            if (!LightRules.triggersUpdate(previous, next)) return
            sources.onBlockChange(position.x, position.y, position.z)
            engine.check(x, position.y, z)
        }
    }

    operator fun get(position: InChunkPosition): LightLevel {
        return section(position.sectionHeight)?.get(position.inSectionPosition) ?: chunk.world.light[chunk.position.x * 16 + position.x, position.y, chunk.position.z * 16 + position.z]
    }
}
