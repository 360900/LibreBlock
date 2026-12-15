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
import org.libreblock.data.world.chunk.light.section.ChunkLightUtil.hasSkyLight
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition

/** Queued light work; runs in packet order, a bounded number per client frame, then the light engine runs. */
class LightTaskQueue(private val world: World) {
    private val tasks = ArrayDeque<LightTask>()
    private val running = Any()
    @Volatile private var frames = false

    fun reset() = synchronized(running) {
        synchronized(tasks) { tasks.clear() }
        world.light.reset()
    }

    fun chunk(position: ChunkPosition, data: LightData) = add(ChunkLightTask(position, data))

    fun update(position: ChunkPosition, data: LightData) = add(UpdateLightTask(position, data))

    fun forget(position: ChunkPosition) = add(ForgetLightTask(position))

    private fun add(task: LightTask) {
        synchronized(tasks) { tasks += task }
    }

    /** Runs one client frame's share of tasks, then the light engine. */
    fun frame() {
        frames = true
        run()
    }

    /** Headless fallback: runs when no client frame has run at all. */
    fun tick() {
        if (!frames) run()
    }

    /** One frame's tasks and engine run; the headless tick and the first client frame never run tasks at the same time. */
    private fun run() = synchronized(running) {
        repeat(count(synchronized(tasks) { tasks.size })) {
            val task = synchronized(tasks) { tasks.removeFirstOrNull() } ?: return@repeat
            task.run()
        }
        world.light.run()
    }

    private fun handoff(position: ChunkPosition, data: LightData) {
        val dimension = world.dimension
        world.light.handoff(position, data.handoff(dimension.sections, dimension.hasSkyLight()))
    }

    private inner class ChunkLightTask(private val position: ChunkPosition, private val data: LightData) : LightTask {
        override fun run() {
            handoff(position, data)
            world.light.setLit(position, true)
            val chunk = world.chunks[position] ?: return
            val dimension = world.dimension
            synchronized(world.light) { // a block change on another thread sets the status of its section too: emptiness is read and set between two of them
                for (height in dimension.minSection..dimension.maxSection) {
                    world.light.setEmpty(position.x, height, position.z, chunk[height]?.blocks?.isEmpty != false)
                }
            }
            world.chunks.markForRender(position)
        }
    }

    private inner class UpdateLightTask(private val position: ChunkPosition, private val data: LightData) : LightTask {
        override fun run() {
            handoff(position, data)
            world.session.events.fire(SectionMarkEvent(world.session, marks(position, data, world.dimension.minSection, world.dimension.sections)))
            world.light.setLit(position, true)
        }
    }

    private inner class ForgetLightTask(private val position: ChunkPosition) : LightTask {
        override fun run() {
            world.light.setLit(position, false)
            world.light.forget(position)
            val dimension = world.dimension
            for (height in dimension.minSection..dimension.maxSection) {
                world.light.setEmpty(position.x, height, position.z, true)
            }
        }
    }

    companion object {

        /** Tasks run in a frame that starts with [queued] tasks (protocol/chunk-format 8.8, other/gaps-11 statement 17). */
        fun count(queued: Int) = if (queued >= 1000) queued else minOf(queued, maxOf(10, queued / 10))

        /** Light update marks (protocol/chunk-format section 7 step 7): each light section with a bit in any of the four masks, with its 26 neighbours, whether loaded or not. */
        fun marks(position: ChunkPosition, data: LightData, minSection: Int, sections: Int): Set<SectionPosition> {
            val marks = LinkedHashSet<SectionPosition>()
            for (i in 0..sections + 1) {
                if (!data.skyMask[i] && !data.blockMask[i] && !data.emptySkyMask[i] && !data.emptyBlockMask[i]) continue
                val y = minSection - 1 + i
                for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) marks += SectionPosition(position.x + dx, y + dy, position.z + dz)
            }
            return marks
        }
    }

    private interface LightTask {
        fun run()
    }
}
