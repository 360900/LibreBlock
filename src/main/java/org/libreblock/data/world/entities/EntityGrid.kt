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

package org.libreblock.data.world.entities

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.physics.entities.EntityPhysics
import kotlin.math.floor

/** The tracked entities by the cells their boxes touch, so that a box test does not visit all of them. */
class EntityGrid {
    private val cells = Long2ObjectOpenHashMap<ArrayList<Group>>()

    /** Boxes over too many cells, tested by every query. */
    private val large = ArrayList<Slot>()
    private var sequence = 0L
    private var query = 0

    /** The entities of one type in a cell. */
    private class Group(val type: EntityType) {
        val slots = ArrayList<Slot>(4)
    }

    private class Range(box: AABB) {
        val minX = cell(box.min.x); val minY = cell(box.min.y); val minZ = cell(box.min.z)
        val maxX = cell(box.max.x); val maxY = cell(box.max.y); val maxZ = cell(box.max.z)
        val large = (maxX - minX + 1L).toDouble() * (maxY - minY + 1L) * (maxZ - minZ + 1L) > MAX_CELLS

        fun same(other: Range) = minX == other.minX && minY == other.minY && minZ == other.minZ && maxX == other.maxX && maxY == other.maxY && maxZ == other.maxZ

        inline fun forEach(visit: (Long) -> Unit) {
            for (x in minX..maxX) for (y in minY..maxY) for (z in minZ..maxZ) visit(key(x, y, z))
        }
    }

    /** The place of one entity in the grid; its physics report every new box. */
    inner class Slot(val entity: Entity, private val sequence: Long) : Comparable<Slot> {
        private var range: Range? = null
        internal val grid get() = this@EntityGrid
        internal var seen = 0
        internal var removed = false

        fun update(box: AABB?) = synchronized(this@EntityGrid) {
            if (removed) return@synchronized
            val next = box?.let { Range(it) }
            val previous = range
            if (next != null && previous != null && next.same(previous)) return@synchronized
            take(previous)
            range = next
            if (next == null) return@synchronized
            if (next.large) {
                large += this
            } else {
                next.forEach { insert(cells.getOrPut(it) { ArrayList(2) }) }
            }
        }

        private fun take(range: Range?) {
            if (range == null) return
            if (range.large) {
                large -= this
                return
            }
            range.forEach {
                val cell = cells.get(it) ?: return@forEach
                val group = cell.find { it.type === entity.type } ?: return@forEach
                val index = group.slots.indexOf(this)
                if (index < 0) return@forEach
                val last = group.slots.removeAt(group.slots.lastIndex)
                if (last !== this) group.slots[index] = last
                if (group.slots.isEmpty()) cell -= group
                if (cell.isEmpty()) cells.remove(it)
            }
        }

        private fun insert(cell: ArrayList<Group>) {
            val group = cell.find { it.type === entity.type } ?: Group(entity.type).also { cell += it }
            group.slots += this
        }

        fun remove() = synchronized(this@EntityGrid) {
            update(null)
            removed = true
        }

        override fun compareTo(other: Slot) = sequence.compareTo(other.sequence)
    }

    fun add(entity: Entity) = synchronized(this) {
        val physics = entity.physics.unsafeCast<EntityPhysics<*>?>() ?: return@synchronized // built without its constructor
        if (physics.gridSlot?.grid === this) return@synchronized
        physics.gridSlot = Slot(entity, sequence++).also { it.update(physics.aabb) }
    }

    fun remove(entity: Entity) = synchronized(this) {
        val physics = entity.physics.unsafeCast<EntityPhysics<*>?>() ?: return@synchronized
        val slot = physics.gridSlot?.takeIf { it.grid === this } ?: return@synchronized
        slot.remove()
        physics.gridSlot = null
    }

    /** The entities whose boxes intersect [area], in the order they were added. [type] is asked with one entity for all of its type. */
    fun intersecting(area: AABB, type: ((Entity) -> Boolean)? = null): List<Entity> = synchronized(this) {
        val range = Range(area)
        val found = ArrayList<Slot>()
        val query = ++query
        fun test(slot: Slot) {
            if (slot.seen == query) return
            slot.seen = query
            if (slot.entity.physics.aabb?.intersects(area) == true) found += slot
        }
        fun test(cell: ArrayList<Group>) {
            for (group in cell) {
                if (type != null && !type(group.slots[0].entity)) continue
                for (slot in group.slots) test(slot)
            }
        }
        for (slot in large) if (type == null || type(slot.entity)) test(slot)
        if (range.large) {
            for (cell in cells.values) test(cell)
        } else {
            range.forEach { key -> cells.get(key)?.let { test(it) } }
        }
        if (found.isEmpty()) return@synchronized emptyList()
        if (found.size > 1) found.sort()
        found.map { it.entity }
    }

    private companion object {
        const val SIZE = 4.0
        const val MAX_CELLS = 64.0
        const val BITS = 21
        const val MASK = (1L shl BITS) - 1

        fun cell(value: Double) = floor(value / SIZE).toInt().coerceIn(-(1 shl 29), 1 shl 29)

        /** Far cells may share a key; the box test sorts that out. */
        fun key(x: Int, y: Int, z: Int) = (x.toLong() and MASK) or ((y.toLong() and MASK) shl BITS) or ((z.toLong() and MASK) shl (2 * BITS))
    }
}
