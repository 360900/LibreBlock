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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.PendingLightLayers
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.column
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.index
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.key
import org.libreblock.data.world.chunk.light.section.ChunkLightUtil.hasSkyLight
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition

/** The client light engine, spec `light/engine`: a block light and, with sky light, a sky light storage. */
class LightEngine(val world: World) {
    private val lit = ConcurrentLongMap<Unit>()
    val block = BlockLightStorage(this)
    val sky = SkyLightStorage(this)
    val hasSky get() = world.dimension.hasSkyLight()

    /** Raised at every publish; readers drop what they resolved before. */
    @Volatile
    var revision = 0
        private set

    private val marks = LongSet()
    private var cachedColumn = Long.MIN_VALUE
    private var cachedChunk: Chunk? = null

    @Synchronized
    fun reset() {
        lit.clear()
        block.reset()
        sky.reset()
        revision++
    }

    fun isLit(sx: Int, sz: Int) = column(sx, sz) in lit

    @Synchronized
    fun handoff(position: ChunkPosition, layers: PendingLightLayers) {
        val bottom = world.dimension.minSection - 1
        for (index in layers.block.indices) {
            val key = key(position.x, bottom + index, position.z)
            layers.block[index]?.let { block.handoff(key, LightLayer.of(it)) }
            layers.sky[index]?.let { sky.handoff(key, LightLayer.of(it)) }
        }
    }

    /** Switches a column's light on or off, section 5. */
    @Synchronized
    fun setLit(position: ChunkPosition, enabled: Boolean) {
        val column = column(position.x, position.z)
        if (!enabled) {
            lit.remove(column)
            return
        }
        lit[column] = Unit
        if (!hasSky) return
        val highest = world.chunks[position]?.light?.sources?.highest() ?: Int.MIN_VALUE
        sky.fill(position.x, position.z, highest)
    }

    /** Section status call for both kinds, 3.1. */
    @Synchronized
    fun setEmpty(sx: Int, sy: Int, sz: Int, empty: Boolean) {
        block.setEmpty(sx, sy, sz, empty)
        if (hasSky) sky.setEmpty(sx, sy, sz, empty)
    }

    /** [setEmpty] for the sections of a column from [bottom] up, one after another. */
    @Synchronized
    fun setEmpty(sx: Int, bottom: Int, sz: Int, empty: BooleanArray) {
        block.setEmpty(sx, bottom, sz, empty)
        if (hasSky) sky.setEmpty(sx, bottom, sz, empty)
    }

    /** [setEmpty] for all sections of a column. */
    @Synchronized
    fun setEmpty(sx: Int, sz: Int) {
        block.setEmpty(sx, sz)
        sky.setEmpty(sx, sz)
    }

    /** Drops the pending layers of a column's light sections. */
    @Synchronized
    fun forget(position: ChunkPosition) {
        val dimension = world.dimension
        for (sy in dimension.minSection - 1..dimension.maxSection + 1) {
            val key = key(position.x, sy, position.z)
            block.forget(key)
            sky.forget(key)
        }
    }

    @Synchronized
    fun check(x: Int, y: Int, z: Int) {
        block.queue(x, y, z)
        if (hasSky) sky.queue(x, y, z)
    }

    /** Runs the block engine, then the sky engine, to completion and issues their re-mesh marks, 2.1. */
    fun run() {
        val sections = synchronized(this) {
            cachedColumn = Long.MIN_VALUE
            marks.addAll(block.run())
            if (hasSky) marks.addAll(sky.run())
            cachedChunk = null
            cachedColumn = Long.MIN_VALUE
            revision++
            val sections = ArrayList<SectionPosition>(marks.size)
            marks.forEach { sections += SectionPosition(LightStorage.x(it), LightStorage.y(it), LightStorage.z(it)) }
            marks.clear()
            sections
        }
        remesh(sections)
    }

    /** Each gathered section once, sections with no chunk included, 12.3. */
    private fun remesh(sections: List<SectionPosition>) {
        if (sections.isEmpty()) return
        world.session.events.fire(SectionMarkEvent(world.session, sections))
    }

    private fun chunk(sx: Int, sz: Int): Chunk? {
        val column = column(sx, sz)
        if (column == cachedColumn) return cachedChunk
        val chunk = world.chunks[ChunkPosition(sx, sz)]
        cachedColumn = column
        cachedChunk = chunk
        return chunk
    }

    /** State at a cell for propagation, 1.7. */
    fun state(x: Int, y: Int, z: Int): Any? {
        val chunk = chunk(x shr 4, z shr 4) ?: return LightRules.UNLOADED
        return chunk[y shr 4]?.blocks?.get(InSectionPosition(x and 0x0F, y and 0x0F, z and 0x0F))
    }

    /** Effective emission at a cell, 1.9. */
    fun emission(x: Int, z: Int, state: Any?): Int {
        val emission = LightRules.emission(state)
        if (emission <= 0 || !isLit(x shr 4, z shr 4)) return 0
        return emission
    }

    /** Source height of a column, [NONE] when its chunk is not loaded. */
    fun source(x: Int, z: Int) = chunk(x shr 4, z shr 4)?.light?.sources?.get(x and 0x0F, z and 0x0F) ?: NONE

    /** Source height of a column, −∞ when its chunk is not loaded. */
    fun reported(x: Int, z: Int) = chunk(x shr 4, z shr 4)?.light?.sources?.get(x and 0x0F, z and 0x0F) ?: Int.MIN_VALUE

    fun block(x: Int, y: Int, z: Int) = block.published[key(x shr 4, y shr 4, z shr 4)]?.get(index(x, y, z)) ?: 0

    fun sky(x: Int, y: Int, z: Int) = if (hasSky) sky.query(x, y, z) else 0

    operator fun get(x: Int, y: Int, z: Int) = LightLevel(block(x, y, z), sky(x, y, z))
    operator fun get(position: BlockPosition) = get(position.x, position.y, position.z)

    companion object {
        const val NONE = Int.MAX_VALUE
    }
}
