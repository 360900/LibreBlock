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

package org.libreblock.data.world.breaking

import org.libreblock.data.world.positions.BlockPosition
import java.util.*
import kotlin.math.floor

/** Active block destruction stages of a level by breaker entity id, rendering/block-breaking-outline rules 9 to 14. */
class BlockBreakingProgress {
    private class Entry(val id: Int, val position: BlockPosition) {
        var stage = 0
        var tick = 0L
    }

    private val entities = HashMap<Int, Entry>()
    private val positions = HashMap<BlockPosition, TreeSet<Entry>>()

    /** Incremented on every change, so renderers can detect one. */
    @Volatile
    var revision = 0
        private set

    private fun remove(entry: Entry) {
        val set = positions[entry.position] ?: return
        set.remove(entry)
        if (set.isEmpty()) positions.remove(entry.position)
    }

    @Synchronized
    fun update(id: Int, position: BlockPosition, stage: Int, time: Long) {
        revision++
        if (stage !in 0 until STAGES) {
            entities.remove(id)?.let { remove(it) }
            return
        }
        var entry = entities[id]
        entry?.let { remove(it) }
        if (entry == null || entry.position != position) {
            entry = Entry(id, position)
            entities[id] = entry
        }
        entry.stage = stage
        entry.tick = time
        positions.getOrPut(position) { TreeSet(ORDER) } += entry
    }

    /** One client level tick at game time [time], after it was incremented. */
    @Synchronized
    fun tick(time: Long) {
        if (time % EXPIRY_PERIOD != 0L) return
        val expired = entities.values.filter { expired(time, it.tick) }
        if (expired.isEmpty()) return
        revision++
        for (entry in expired) {
            entities.remove(entry.id)
            remove(entry)
        }
    }

    /** The rendered stage at [position]: the maximum of all breakers there. */
    @Synchronized
    operator fun get(position: BlockPosition): Int? = positions[position]?.last()?.stage

    /** Every position with its rendered stage. */
    @Synchronized
    fun stages(): Map<BlockPosition, Int> = positions.mapValues { it.value.last().stage }

    @Synchronized
    fun clear() {
        revision++
        entities.clear()
        positions.clear()
    }

    companion object {
        const val STAGES = 10
        const val EXPIRY_PERIOD = 20L
        const val EXPIRY_AGE = 400L
        private val ORDER = compareBy<Entry>({ it.stage }, { it.id })

        /** Whether an entry updated at [tick] expires on the level tick at game time [time]. */
        fun expired(time: Long, tick: Long) = time % EXPIRY_PERIOD == 0L && time - tick > EXPIRY_AGE

        /** The stage of local breaking progress [progress]. */
        fun stage(progress: Float) = if (progress > 0.0f) floor(progress * 10.0f).toInt() else -1
    }
}
