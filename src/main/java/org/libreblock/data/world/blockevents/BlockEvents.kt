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

package org.libreblock.data.world.blockevents

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockActionEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.PushResult
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Instruments
import org.libreblock.data.registries.blocks.properties.MultipartDirections
import org.libreblock.data.registries.blocks.properties.PistonTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.materials.PushReactions
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.gui.rendering.particle.types.render.texture.simple.NoteParticle
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.pow

/** Client handling of `minecraft:block_event`, spec `world/block-events`. */
object BlockEvents {
    private const val PUSH_LIMIT = 12
    private val UPDATE_ORDER = arrayOf(Directions.WEST, Directions.EAST, Directions.NORTH, Directions.SOUTH, Directions.DOWN, Directions.UP)
    private val NO_DESTROY_EVENT = setOf("fire", "soul_fire")
    private val IMITATIONS = mapOf(
        Instruments.ZOMBIE to "zombie",
        Instruments.SKELETON to "skeleton",
        Instruments.CREEPER to "creeper",
        Instruments.DRAGON to "ender_dragon",
        Instruments.WITHER_SKELETON to "wither_skeleton",
        Instruments.PIGLIN to "piglin",
    )
    private val EXTEND = minecraft("block.piston.extend")
    private val CONTRACT = minecraft("block.piston.contract")

    /** A sound the handler requests; on the client the request is silent, the server sends the audible copy. */
    data class SoundRequest(val sound: ResourceLocation, val position: Vec3d, val category: SoundCategories, val volume: Float, val pitch: Float)

    fun handle(session: PlaySession, position: BlockPosition, action: Int, parameter: Int): SoundRequest? {
        val state = session.world[position] ?: return null
        return when (state.path) {
            "note_block" -> note(session, position, state)
            "piston", "sticky_piston" -> when (action) {
                0 -> extend(session, position, state)
                1, 2 -> retract(session, position, state, action, parameter)
                else -> null
            }
            "jigsaw" -> null
            else -> {
                (entity(session, position) as? BlockActionEntity)?.setBlockActionData(action, parameter)
                null
            }
        }
    }

    private val BlockState.path get() = block.identifier.path

    private fun entity(session: PlaySession, position: BlockPosition): BlockEntity? {
        val world = session.world
        val existing = world.getBlockEntityOrNull(position)
        if (world[position]?.path == "moving_piston") return existing
        return world.getBlockEntity(position)?.also { if (it !== existing) world.invalidate(position) }
    }

    private fun note(session: PlaySession, position: BlockPosition, state: BlockState): SoundRequest? {
        val instrument = state.getOrNull(BlockProperties.INSTRUMENT) ?: Instruments.HARP
        var pitch = 1.0f
        val sound = when (instrument) {
            in IMITATIONS -> minecraft("block.note_block.imitate.${IMITATIONS[instrument]}")
            Instruments.CUSTOM_HEAD -> (entity(session, position + Directions.UP) as? SkullBlockEntity)?.noteBlockSound?.let { ResourceLocation.of(it) } ?: return null
            else -> {
                val note = state.getOrNull(BlockProperties.NOTE) ?: 0
                pitch = 2.0.pow((note - 12) / 12.0).toFloat()
                session.registries.particleType[NoteParticle]?.let { LevelEventHandler.insertParticle(session, it, Vec3d(position.x + 0.5, position.y + 1.2, position.z + 0.5), MVec3d(note / 24.0, 0.0, 0.0)) }
                minecraft("block.note_block.${instrument.names.firstOrNull() ?: instrument.name.lowercase()}")
            }
        }
        session.world.random.nextLong()
        return SoundRequest(sound, position.center, SoundCategories.RECORD, 3.0f, pitch)
    }

    private fun extend(session: PlaySession, position: BlockPosition, state: BlockState): SoundRequest? {
        val facing = state.facing
        val type = state.pistonType
        val plan = PushPlan(session, position, facing, true)
        if (!plan.resolve()) return null
        plan.apply(type)
        if (state.getOrNull(BlockProperties.PISTON_EXTENDED) != true) {
            session.world[position] = state.withProperties(BlockProperties.PISTON_EXTENDED to true)
            shapeUpdates(session, position)
        }
        return SoundRequest(EXTEND, position.center, SoundCategories.BLOCK, 0.5f, 0.6f + 0.25f * session.world.random.nextFloat())
    }

    private fun retract(session: PlaySession, position: BlockPosition, state: BlockState, action: Int, parameter: Int): SoundRequest {
        val world = session.world
        val facing = state.facing
        val type = state.pistonType
        val front = position + facing
        val two = front + facing

        (entity(session, front) as? PistonBlockEntity)?.finishNow()
        val source = state.withProperties(BlockProperties.FACING to Directions[(parameter and 0x07) % Directions.SIZE], BlockProperties.PISTON_EXTENDED to false)
        placeMoving(session, position, source, facing, type, extending = false, source = true)

        val extending = if (type == PistonTypes.STICKY && world[two]?.path == "moving_piston") (world.getBlockEntityOrNull(two) as? PistonBlockEntity)?.takeIf { it.facing == facing && it.extending } else null
        when {
            extending != null -> extending.finishNow()
            type == PistonTypes.STICKY && action == 1 && canPull(session, position, two, facing) -> {
                if (world[front]?.path == "piston_head") world[front] = null
                val plan = PushPlan(session, position, facing, false)
                if (plan.resolve()) plan.apply(type)
            }
            else -> {
                world[front] = world[front]?.fluidBlock(session)
                shapeUpdates(session, front)
            }
        }
        return SoundRequest(CONTRACT, position.center, SoundCategories.BLOCK, 0.5f, 0.6f + 0.15f * world.random.nextFloat())
    }

    private fun canPull(session: PlaySession, piston: BlockPosition, position: BlockPosition, facing: Directions): Boolean {
        val state = session.world[position] ?: return false
        if (verdict(session, piston, position, facing.inverted, facing, false) != PushResult.MOVE) return false
        return state.path == "piston" || state.path == "sticky_piston" || BlockFlags[state.block.identifier]?.push == PushReactions.NORMAL
    }

    private fun BlockState.fluidBlock(session: PlaySession): BlockState? = when {
        path == "water" || path == "lava" -> this
        BlockStateFlags.WATERLOGGED in flags -> session.registries.block[minecraft("water")]?.states?.default
        else -> null
    }

    /** Move verdict of world/block-events, Piston and sticky piston item 2. */
    private fun verdict(session: PlaySession, piston: BlockPosition, position: BlockPosition, push: Directions, connection: Directions, destroy: Boolean): PushResult {
        val world = session.world
        val dimension = world.dimension
        if (position.y < dimension.minY || position.y > dimension.maxY || world.border.isOutside(position)) return PushResult.BLOCK
        val state = world[position] ?: return PushResult.MOVE
        if (push == Directions.DOWN && position.y == dimension.minY || push == Directions.UP && position.y == dimension.maxY) return PushResult.BLOCK
        if (state.path == "piston" || state.path == "sticky_piston") return if (state.getOrNull(BlockProperties.PISTON_EXTENDED) == true) PushResult.BLOCK else PushResult.MOVE
        if (state.block.base.unbreakable) return PushResult.BLOCK
        return when (BlockFlags[state.block.identifier]?.push ?: PushReactions.BLOCK) {
            PushReactions.BLOCK -> PushResult.BLOCK
            PushReactions.DESTROY -> if (destroy) PushResult.DESTROY else PushResult.BLOCK
            PushReactions.PUSH_ONLY -> if (push == connection) PushResult.MOVE else PushResult.BLOCK
            PushReactions.NORMAL -> if (BlockEntityTypes.typeOf(state.block.identifier) != null) PushResult.BLOCK else PushResult.MOVE
        }
    }

    private fun placeMoving(session: PlaySession, position: BlockPosition, moved: BlockState?, facing: Directions, type: PistonTypes, extending: Boolean, source: Boolean) {
        session.world[position] = session.registries.block[minecraft("moving_piston")]!!.states.default.withProperties(BlockProperties.FACING to facing, BlockProperties.PISTON_TYPE to type)
        (session.world.getBlockEntity(position) as? PistonBlockEntity)?.setMovement(moved, facing, extending, source, 0.0f)
        shapeUpdates(session, position)
    }

    private val BlockState.facing get() = getOrNull(BlockProperties.FACING) ?: Directions.NORTH

    private val BlockState.pistonType get() = if (path == "sticky_piston") PistonTypes.STICKY else PistonTypes.NORMAL

    /**
     * Neighbour shape updates around a changed position. Only the redstone wire side facing the change is modelled:
     * it loses its connection when that neighbour became air or a moving piston, and a wire left with no side becomes the isolated cross.
     */
    private fun shapeUpdates(session: PlaySession, position: BlockPosition) {
        val world = session.world
        if (world[position].let { it != null && it.path != "moving_piston" }) return
        if (world[position + Directions.DOWN]?.path == "redstone_wire" || world[position + Directions.UP]?.path == "redstone_wire") return
        for (direction in UPDATE_ORDER) {
            if (direction.axis == Axes.Y) continue
            val wire = position + direction
            val state = world[wire]?.takeIf { it.path == "redstone_wire" } ?: continue
            val side = state.side(direction.inverted) ?: continue
            if (state.properties[side] == MultipartDirections.NONE) continue
            val sides = Directions.SIDES.mapNotNull { state.side(it) }
            val next = state.properties.toMutableMap().apply { this[side] = MultipartDirections.NONE }
            if (sides.all { next[it] == MultipartDirections.NONE }) sides.forEach { next[it] = MultipartDirections.SIDE }
            world[wire] = state.withProperties(next)
        }
    }

    private fun BlockState.side(direction: Directions) = properties.keys.firstOrNull { it.name == direction.name.lowercase() }

    private class PushPlan(private val session: PlaySession, val piston: BlockPosition, val facing: Directions, val extending: Boolean) {
        val direction = if (extending) facing else facing.inverted
        val moved = mutableListOf<BlockPosition>()
        val destroyed = mutableListOf<BlockPosition>()

        private fun verdict(position: BlockPosition, connection: Directions, destroy: Boolean) = verdict(session, piston, position, direction, connection, destroy)

        fun resolve(): Boolean {
            val start = if (extending) piston + facing else piston + facing + facing
            if (verdict(start, facing, false) == PushResult.BLOCK) {
                if (session.world[start]?.let { BlockFlags[it.block.identifier]?.push } != PushReactions.DESTROY) return false
                destroyed += start
                return true
            }
            return addLine(start, facing) && addBranches()
        }

        private fun addLine(start: BlockPosition, connection: Directions): Boolean {
            var state = session.world[start] ?: return true
            if (verdict(start, connection, false) != PushResult.MOVE || start == piston || start in moved) return true
            var n = 1
            if (n + moved.size > PUSH_LIMIT) return false
            while (state.sticky) {
                val probe = start.offset(-n)
                val probed = session.world[probe] ?: break
                if (!canStick(state, probed) || verdict(probe, direction.inverted, false) != PushResult.MOVE || probe == piston) break
                state = probed
                if (++n + moved.size > PUSH_LIMIT) return false
            }
            for (i in n - 1 downTo 0) moved += start.offset(-i)

            var i = 1
            while (true) {
                val q = start.offset(i)
                val k = moved.indexOf(q)
                if (k >= 0) {
                    val last = moved.subList(moved.size - n, moved.size).toList()
                    val middle = moved.subList(k, moved.size - n).toList()
                    for (index in moved.size - 1 downTo k) moved.removeAt(index)
                    moved += last
                    moved += middle
                    for (j in 0..k + n) if (!addBranchesAt(moved[j])) return false
                    return true
                }
                session.world[q] ?: return true
                val result = verdict(q, direction, true)
                if (result == PushResult.BLOCK || q == piston) return false
                if (result == PushResult.DESTROY) {
                    destroyed += q
                    return true
                }
                if (moved.size >= PUSH_LIMIT) return false
                moved += q
                n++
                i++
            }
        }

        private fun addBranches(): Boolean {
            var index = 0
            while (index < moved.size) if (!addBranchesAt(moved[index++])) return false
            return true
        }

        private fun addBranchesAt(position: BlockPosition): Boolean {
            val state = session.world[position] ?: return true
            if (!state.sticky) return true
            for (c in Directions.VALUES) {
                if (c.axis == direction.axis) continue
                val q = position + c
                if (canStick(state, session.world[q]) && !addLine(q, c)) return false
            }
            return true
        }

        fun apply(type: PistonTypes) {
            val world = session.world
            val states = moved.map { world[it] }
            for (position in destroyed.asReversed()) {
                val old = world[position] ?: continue
                if (BlockEntityTypes.typeOf(old.block.identifier) != null) world.getBlockEntity(position)
                if (old.path !in NO_DESTROY_EVENT) LevelEventHandler.handle(session, 2001, position, session.registries.blockState.getId(old), false)
                world[position] = null
            }
            val pending = PendingDeletions().apply { moved.forEach { this += it } }
            for (index in moved.indices.reversed()) {
                val destination = moved[index] + direction
                pending -= destination
                placeMoving(session, destination, states[index], facing, PistonTypes.NORMAL, extending, false)
            }
            if (extending) {
                val front = piston + facing
                pending -= front
                val head = session.registries.block[minecraft("piston_head")]!!.states.default
                placeMoving(session, front, head.withProperties(BlockProperties.FACING to facing, BlockProperties.PISTON_TYPE to type, BlockProperties.PISTON_SHORT to false), facing, type, true, true)
            }
            val vacated = pending.entries()
            for (position in vacated) world[position] = null
            for (position in vacated) shapeUpdates(session, position)
        }

        private fun BlockPosition.offset(amount: Int) = BlockPosition(x + direction.x * amount, y + direction.y * amount, z + direction.z * amount)

        private val BlockState.sticky get() = path == "slime_block" || path == "honey_block"

        private fun canStick(first: BlockState, second: BlockState?): Boolean {
            if (second == null) return first.sticky
            if (first.sticky && second.sticky) return first.block == second.block
            return first.sticky || second.sticky
        }
    }

    /** Iteration order of the pending deletions, world/block-events, Pending-deletion order. */
    private class PendingDeletions {
        private var buckets = Array(16) { mutableListOf<BlockPosition>() }

        operator fun plusAssign(position: BlockPosition) {
            val bucket = buckets[bucket(position, buckets.size)]
            bucket += position
            if (bucket.size > 8 && buckets.size < 64) {
                val old = buckets
                buckets = Array(old.size * 2) { mutableListOf() }
                for (entries in old) for (entry in entries) buckets[bucket(entry, buckets.size)] += entry
            }
        }

        operator fun minusAssign(position: BlockPosition) {
            buckets[bucket(position, buckets.size)].remove(position)
        }

        fun entries(): List<BlockPosition> = buckets.flatMap { it }

        private fun bucket(position: BlockPosition, size: Int): Int {
            val hash = (position.y + 31 * position.z) * 31 + position.x
            return (size - 1) and (hash xor (hash ushr 16))
        }
    }
}
