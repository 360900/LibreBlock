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

package org.libreblock.gui.rendering.chunk.transients

import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import java.util.*
import java.util.concurrent.ConcurrentLinkedQueue

/** The client's transient blocks of spec other/gaps-8 Part 6; one per render context, so they survive dimension changes and disconnects. */
class TransientBlocks {
    class Entry(val position: BlockPosition, val state: BlockState?, val arrival: Long, val expiry: Long, val biome: Biome?)

    private class Arrival(val position: BlockPosition, val state: BlockState?, val arrival: Long)
    private class Removal(val section: SectionPosition, val start: Long)

    private val arrivals = ConcurrentLinkedQueue<Arrival>()
    private val removals = ConcurrentLinkedQueue<Removal>()
    private val active = LinkedHashMap<BlockPosition, Entry>()

    /** Nothing to draw and no removal pending: a skipped layer must not leave removals queued, they would pile up while no transient block is shown. */
    val empty get() = synchronized(active) { active.isEmpty() } && arrivals.isEmpty() && removals.isEmpty()

    /** Statement 31: queued with the monotonic ns [arrival] at handling. */
    fun add(position: BlockPosition, state: BlockState?, arrival: Long) {
        arrivals += Arrival(position, state, arrival)
    }

    /** Statement 34: a section's mesh was replaced or it was queued for visibility propagation again; [start] is its current mesh's compile start, 0 when empty. */
    fun remove(section: SectionPosition, start: Long) {
        removals += Removal(section, start)
    }

    /** Statement 32, on a frame that extracts the level: entries expire [LIFETIME] ms after [now]; a replaced position keeps its place. */
    fun drain(now: Long, biome: (BlockPosition) -> Biome?) {
        while (true) {
            val arrival = arrivals.poll() ?: break
            val entry = Entry(arrival.position, arrival.state, arrival.arrival, now + LIFETIME, biome(arrival.position))
            synchronized(active) { active[arrival.position] = entry }
        }
    }

    /** Statement 33, on a frame that draws the level: pending removals, then expiry at monotonic ms [now]; returns the entries to draw in order. */
    fun frame(now: Long): List<Entry> = synchronized(active) {
        while (true) {
            val removal = removals.poll() ?: break
            val iterator = active.values.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.arrival > removal.start) break
                if (entry.position.sectionPosition == removal.section) iterator.remove()
            }
        }
        active.values.removeIf { now >= it.expiry }
        active.values.toList()
    }

    companion object {
        const val LIFETIME = 1000L
        private val blocks = WeakHashMap<RenderContext, TransientBlocks>()

        /** The render context's transient blocks, kept across its sessions (statement 35). */
        fun of(context: RenderContext): TransientBlocks = synchronized(blocks) { blocks.getOrPut(context) { TransientBlocks() } }
    }
}
