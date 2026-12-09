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

package org.libreblock.data.world.chunk.light

import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.section.ChunkLightUtil.hasSkyLight
import org.libreblock.data.world.chunk.update.chunk.ChunkDataUpdate
import org.libreblock.data.world.positions.ChunkPosition

/** Queued light work; runs in packet order, a bounded number per client frame, before the light engine. */
class LightTaskQueue(private val world: World) {
    private val tasks = ArrayDeque<LightTask>()
    private val pending = HashMap<ChunkPosition, PendingLightLayers>()
    private val enabled = HashSet<ChunkPosition>()
    @Volatile private var frames = false

    fun reset() {
        synchronized(tasks) { tasks.clear() }
        pending.clear()
        enabled.clear()
    }

    fun chunk(position: ChunkPosition, data: LightData) = add(ChunkLightTask(position, data))

    fun update(position: ChunkPosition, data: LightData) = add(UpdateLightTask(position, data))

    fun forget(position: ChunkPosition, chunk: Chunk?) = add(ForgetLightTask(position, chunk))

    /** A chunk that just entered storage takes over layers handed over while it did not exist. */
    fun adopt(position: ChunkPosition, chunk: Chunk) {
        pending.remove(position)?.let { chunk.light.handoff(it) }
        if (enabled.remove(position)) chunk.light.enabled = true
    }

    private fun add(task: LightTask) {
        synchronized(tasks) { tasks += task }
    }

    /** Runs one client frame's share of tasks. */
    fun frame() {
        frames = true
        run()
    }

    /** Headless fallback: runs when no client frame has run at all. */
    fun tick() {
        if (!frames) run()
    }

    private fun run() {
        val queued = synchronized(tasks) { tasks.size }
        if (queued == 0) return
        val count = if (queued >= 1000) queued else maxOf(10, queued / 10)
        repeat(minOf(count, queued)) {
            val task = synchronized(tasks) { tasks.removeFirst() }
            task.run()
        }
    }

    private fun handoff(position: ChunkPosition, data: LightData): Chunk? {
        val dimension = world.dimension
        val layers = data.handoff(dimension.sections, dimension.hasSkyLight())
        val chunk = world.chunks.stored(position)

        if (chunk != null) {
            chunk.light.handoff(layers)
        } else {
            pending.getOrPut(position) { PendingLightLayers(dimension.sections) }.merge(layers)
            enabled += position
        }
        return chunk
    }

    private fun PendingLightLayers.merge(other: PendingLightLayers) {
        for (index in sky.indices) {
            other.sky[index]?.let { sky[index] = it }
            other.block[index]?.let { block[index] = it }
        }
    }

    /** Fires re-render marks for the given section heights of the chunk and its eight neighbours. */
    private fun mark(chunk: Chunk, heights: Collection<Int>) {
        markChunk(chunk, heights)
        for (neighbour in chunk.neighbours.array) {
            if (neighbour == null) continue
            markChunk(neighbour, heights)
        }
    }

    private fun markChunk(chunk: Chunk, heights: Collection<Int>) {
        val sections = heights.mapNotNull { chunk.sections[it] }.toSet()
        if (sections.isEmpty()) return
        ChunkDataUpdate(chunk, sections).fire(world.session)
    }

    private fun markLoaded(position: ChunkPosition, chunk: Chunk, heights: Collection<Int>) {
        if (world.chunks[position] !== chunk) return
        mark(chunk, heights)
    }

    private inner class ChunkLightTask(private val position: ChunkPosition, private val data: LightData) : LightTask {
        override fun run() {
            val chunk = handoff(position, data) ?: return
            if (world.chunks[position] !== chunk) return
            for (section in chunk.sections.sections) {
                if (section == null) continue
                section.light.empty = section.blocks.count == 0
            }
            markLoaded(position, chunk, chunk.sections.sections.filterNotNull().map { it.height })
        }
    }

    private inner class UpdateLightTask(private val position: ChunkPosition, private val data: LightData) : LightTask {
        override fun run() {
            val chunk = handoff(position, data) ?: return
            val minSection = world.dimension.minSection
            val heights = HashSet<Int>()
            for (i in 0..world.dimension.sections + 1) {
                if (!data.skyMask[i] && !data.blockMask[i] && !data.emptySkyMask[i] && !data.emptyBlockMask[i]) continue
                heights += minSection - 1 + i
            }
            markLoaded(position, chunk, heights)
        }
    }

    private inner class ForgetLightTask(private val position: ChunkPosition, private val storedChunk: Chunk?) : LightTask {
        override fun run() {
            pending.remove(position)
            enabled.remove(position)
            val chunk = storedChunk ?: world.chunks.stored(position) ?: return
            chunk.light.enabled = false
            chunk.light.pending = null
            for (section in chunk.sections.sections) {
                if (section == null) continue
                section.light.empty = true
            }
        }
    }

    private interface LightTask {
        fun run()
    }
}
