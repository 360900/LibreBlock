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

package org.libreblock.physics.parts

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.entities.EntityEffects.inRain
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.handler.entity.StepHandler
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.pixlyzer.snow.PowderSnowBlock
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.light.engine.LongSet
import org.libreblock.data.world.iterator.ChunkCursor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.physics.entities.EntityPhysics
import kotlin.math.abs

object InsideBlocksPhysics {
    private val FIRE = minecraft("fire")
    private val SOUL_FIRE = minecraft("soul_fire")
    private val POWDER_SNOW = minecraft("powder_snow")
    private val LAVA_CAULDRON = minecraft("lava_cauldron")
    private val WATER_CAULDRON = minecraft("water_cauldron")
    private val POWDER_SNOW_CAULDRON = minecraft("powder_snow_cauldron")
    private const val SHRINK = 1.0E-5f.toDouble()
    private const val SHORT = 1.0E-5f.toDouble()
    private const val PRECISE_LENGTH = 0.99999
    /** A move can be endless: of a longer one only the boxes at its start and end count. */
    private const val MAX_SWEPT_CELLS = 1048576.0
    private const val CLOSING = 9.9999994E-11
    private val COLLISION_ORDER = intArrayOf(1, 0, 2)

    private operator fun Vec3d.get(axis: Int) = when (axis) {
        0 -> x
        1 -> y
        else -> z
    }

    private fun collisionOrder(delta: Vec3d) = if (abs(delta.z) > abs(delta.x)) intArrayOf(1, 2, 0) else COLLISION_ORDER

    private fun range(min: IntArray, max: IntArray, direction: IntArray, axis: Int) = if (direction[axis] < 0) (max[axis] downTo min[axis]) else (min[axis]..max[axis])

    private inline fun forEachCell(box: AABB, order: IntArray, direction: IntArray, consumer: (BlockPosition) -> Unit) {
        val min = intArrayOf(box.min.x.floor.clampX(), maxOf(box.min.y.floor, BlockPosition.MIN_Y), box.min.z.floor.clampZ())
        val max = intArrayOf(box.max.x.floor.clampX(), minOf(box.max.y.floor, BlockPosition.MAX_Y), box.max.z.floor.clampZ())
        val cell = IntArray(3)
        for (a in range(min, max, direction, order[0])) {
            cell[order[0]] = a
            for (b in range(min, max, direction, order[1])) {
                cell[order[1]] = b
                for (c in range(min, max, direction, order[2])) {
                    cell[order[2]] = c
                    consumer(BlockPosition(cell[0], cell[1], cell[2]))
                }
            }
        }
    }

    private fun AABB.contains(cell: BlockPosition): Boolean {
        return cell.x >= min.x.floor && cell.x <= max.x.floor && cell.y >= min.y.floor && cell.y <= max.y.floor && cell.z >= min.z.floor && cell.z <= max.z.floor
    }

    private fun AABB.cells() = (max.x - min.x + 1.0) * (max.y - min.y + 1.0) * (max.z - min.z + 1.0)

    private fun AABB.cover(other: AABB) = AABB(minOf(min.x, other.min.x), minOf(min.y, other.min.y), minOf(min.z, other.min.z), maxOf(max.x, other.max.x), maxOf(max.y, other.max.y), maxOf(max.z, other.max.z))

    fun EntityPhysics<*>.applyInsideBlocks() {
        val world = entity.session.world
        var below: BlockState? = null
        if (onGround) {
            val position = getOnPosition(EntityPhysics.FALL_OFFSET)
            val state = world[position]
            if (state != null && state.block is StepHandler && !entity.isSneaking) state.block.onEntityStep(entity, this, position, state)
            below = state
        }
        val aabb = aabb ?: return
        val split = moves.isNotEmpty()
        val used = if (split) ArrayList(moves) else arrayListOf(tickStart to position)
        if (split && (used.last().second - position).length2() > CLOSING) used += used.last().second to position

        val water = runInsideBlocksPass(aabb, used, split)

        var descent = 0.0
        for ((start, end) in used) descent += end.y - start.y
        if (descent < 0.0) fallDistance -= descent.toFloat()
        val multiplier = when {
            water -> 0.0f
            submersion[LavaFluid] > 0.0 -> 0.5f
            else -> 1.0f
        }
        if (multiplier < 1.0f) fallDistance *= multiplier
        if (onGround) {
            if (fallDistance > 0.0f) land(below, fallDistance.toDouble())
            fallDistance = 0.0f
        }
        moves.clear()
        tickStart = position
    }

    /** physics/movement 77 and 115, rendering/entity-light-shadows A6a case 3: a piston move runs one extra pass for that move alone. */
    fun EntityPhysics<*>.applyPushedInsideBlocks(start: Vec3d) {
        val recorded = ArrayList(moves)
        val begin = tickStart
        moves.clear()
        moves += start to position
        applyInsideBlocks()
        moves += recorded
        tickStart = begin
    }

    /** A pass over the box at the current position alone, x innermost, then y, then z, each ascending, with no fall update (legacy minecart moves). */
    fun EntityPhysics<*>.applyInsideBlocksAtEnd() {
        val aabb = aabb ?: return
        runInsideBlocksPass(aabb, listOf(position to position), split = false)
    }

    fun EntityPhysics<*>.applyInsideBlocksSegment(start: Vec3d, end: Vec3d) {
        val aabb = aabb ?: return
        runInsideBlocksPass(aabb, listOf(start to end), split = false)
    }

    private fun EntityPhysics<*>.runInsideBlocksPass(aabb: AABB, used: List<Pair<Vec3d, Vec3d>>, split: Boolean): Boolean {
        val world = entity.session.world
        val low = aabb.min - position
        val high = aabb.max - position
        fun box(at: Vec3d) = AABB(at + low, at + high).shrink(SHRINK)

        val blocks = ChunkCursor(world)
        val visited = LongSet()
        var water = false
        val fluids = entity.session.registries.fluid
        val burning = BurningStep(entity)
        fun visit(cell: BlockPosition, end: AABB, long: Boolean) {
            if (!visited.add(cell.raw)) return
            if (!long && !end.intersects(AABB(cell.x.toDouble(), cell.y.toDouble(), cell.z.toDouble(), cell.x + 1.0, cell.y + 1.0, cell.z + 1.0))) return
            val state = blocks[cell] ?: return
            if (state.block is PowderSnowBlock && !state.block.isInside(entity, cell, state, end)) return
            if (fluids.water?.matches(state) == true) water = true
            burning.visit(state, cell, end)
            if (state.block is EntityCollisionHandler) state.block.onEntityCollision(entity, this, cell, state)
        }

        fun part(start: Vec3d, end: Vec3d, order: IntArray) {
            val delta = end - start
            val from = box(start)
            val to = box(end)
            val length = delta.length()
            if (length < SHORT) {
                forEachCell(to, intArrayOf(2, 1, 0), intArrayOf(1, 1, 1)) { visit(it, to, false) }
                return burning.apply()
            }
            val long = length > PRECISE_LENGTH
            val direction = IntArray(3) { if (delta[it] < 0.0) -1 else 1 }
            forEachCell(from, order, direction) { visit(it, to, long) }
            val swept = from.cover(to)
            if (swept.cells() <= MAX_SWEPT_CELLS) forEachCell(swept, order, direction) { if (!to.contains(it)) visit(it, to, long) }
            forEachCell(to, order, direction) { visit(it, to, long) }
            burning.apply()
        }

        for ((start, end) in used) {
            val delta = end - start
            if (!split) {
                part(start, end, collisionOrder(delta))
                continue
            }
            val axes = collisionOrder(delta)
            var current = start
            for (axis in axes) {
                if (delta[axis] == 0.0 && (axis != axes[0] || delta.length2() != 0.0)) continue
                val next = when (axis) {
                    0 -> Vec3d(end.x, current.y, current.z)
                    1 -> Vec3d(current.x, end.y, current.z)
                    else -> Vec3d(current.x, current.y, end.z)
                }
                val order = if (axis == 1) intArrayOf(1, 0, 2) else intArrayOf(1, axis, 2 - axis)
                part(current, next, order)
                current = next
            }
        }
        BurningStep.rain(entity)
        return water
    }

    /** Fire, lava and extinguishing of one step of an inside-block pass (rendering/entity-light-shadows A6a case 3). */
    class BurningStep(private val entity: Entity) {
        private val fluids = entity.session.registries.fluid
        private var fire = false
        private var lava = false
        private var extinguish = false

        fun visit(state: BlockState, cell: BlockPosition, box: AABB) {
            if (fluids.water?.matches(state) == true) extinguish = true
            if (fluids.lava?.matches(state) == true) lava = true
            when (state.block.identifier) {
                FIRE, SOUL_FIRE -> fire = true
                POWDER_SNOW -> extinguish = true
                LAVA_CAULDRON -> if (state.inside(cell, box)) lava = true
                WATER_CAULDRON, POWDER_SNOW_CAULDRON -> if (state.inside(cell, box)) extinguish = true
            }
        }

        /** Fire ignition, then lava ignition, then extinguishing. */
        fun apply() {
            if (!entity.isFireImmune) {
                if (fire) entity.ignite(Entity.FIRE_IGNITION)
                if (lava) entity.ignite(Entity.LAVA_IGNITION)
            }
            if (extinguish) entity.burningTime = 0
            fire = false
            lava = false
            extinguish = false
        }

        private fun BlockState.inside(cell: BlockPosition, box: AABB): Boolean {
            val shape = BlockShapes[block.identifier]?.entityInside(shapeProperties(), cell) ?: return true
            return (shape + cell).intersects(box)
        }

        companion object {
            /** After the pass an entity in rain stops burning. */
            fun rain(entity: Entity) {
                if (entity.inRain) entity.burningTime = 0
            }
        }
    }
}
