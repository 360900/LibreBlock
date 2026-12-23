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

package org.libreblock.data.registries.blocks.updates

import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition

/** The neighbour shape updates a client runs after a local block write, see spec `block/shape-updates`. */
object ShapeUpdates {
    const val CHAIN_LIMIT = 1000000
    private const val HEAD_AGE = 25
    private const val CORAL_DRAW = 40
    val ORDER = arrayOf(Directions.WEST, Directions.EAST, Directions.NORTH, Directions.SOUTH, Directions.DOWN, Directions.UP)
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)
    private val FIRE_FACES = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST, Directions.UP)
    private val chain = ThreadLocal.withInitial { IntArray(2) }

    /** What the update rules read of the client level besides placement (statements 5, 7 and 47). */
    interface Level : BlockPlacement.Level {
        /** One float from the client level's shared random source. */
        fun float(): Float = 0.0f

        /** The stored bees of the client block entity at [position] that have no flower position while the hive has one (statement 47). */
        fun flowerless(position: BlockPosition): Int = 0
    }

    open class WorldLevel(world: World) : BlockPlacement.WorldLevel(world), Level {
        override fun float() = world.random.nextFloat()
        override fun flowerless(position: BlockPosition): Int {
            val hive = world.getBlockEntity(position) as? BeehiveBlockEntity ?: return 0
            return if (hive.flowerPosition == null) 0 else hive.bees.count { it.entityData?.containsKey("flower_pos") != true }
        }
    }

    /**
     * R of statement 3 for [state] at [position], updated from direction [from] where [neighbour] is the captured state of the changed block:
     * the new state, [state] itself when nothing changes, or null for air.
     */
    fun update(level: Level, position: BlockPosition, state: BlockState, from: Directions, neighbour: BlockState?): BlockState? = with(BlockSurvival) {
        with(BlockPlacement) {
            val id = state.block.identifier
            if (id.namespace != "minecraft") return state
            val path = id.path
            val name = from.lowerName()
            val side = from.axis != Axes.Y
            val changed = position + from
            val other = neighbour.path()
            fun BlockState.set(key: String, value: Any) = with(key, value) ?: this
            fun survives() = BlockSurvival.survives(level, position, state)
            when {
                path.endsWith("_fence") -> if (side) state.set(name, level.fenceConnects(state, neighbour, changed, from)) else state
                bars(path) -> if (side) state.set(name, level.barsConnect(neighbour, changed, from)) else state
                path.endsWith("_wall") -> when (from) {
                    Directions.DOWN -> state
                    Directions.UP -> level.wall(state, neighbour, changed) { state.value(it.lowerName()) != "none" }
                    else -> level.wallConnects(neighbour, changed, from).let { connects -> level.wall(state, level[position + Directions.UP], position + Directions.UP) { if (it == from) connects else state.value(it.lowerName()) != "none" } }
                } ?: state

                path.endsWith("_fence_gate") -> if (side && from.axis != state.facing().axis) state.set("in_wall", level.has("walls", neighbour) || level.has("walls", level[position + from.inverted])) else state
                path.endsWith("_stairs") -> if (side) level.stairs(state, position, state.facing(), state.value("half") == "top") ?: state else state
                path == "tripwire" -> if (side) state.set(name, other == "tripwire" || other == "tripwire_hook" && neighbour!!.facing() == from.inverted) else state
                path == "chorus_plant" -> if (!survives()) state else state.set(name, other == "chorus_plant" || other == "chorus_flower" || from == Directions.DOWN && level.has("supports_chorus_plant", neighbour))
                path in MUSHROOM_BLOCKS -> if (neighbour?.block == state.block) state.set(name, false) else state
                path == "pale_moss_carpet" -> level.carpet(position, state)
                path == "redstone_wire" -> level.wire(position, state, from, neighbour)
                path == "chest" || path == "trapped_chest" || path.endsWith("copper_chest") -> level.chest(state, from, neighbour)
                path.endsWith("_door") -> {
                    val half = state.value("half")
                    when {
                        from == (if (half == "upper") Directions.DOWN else Directions.UP) -> if (other.endsWith("_door") && neighbour.value("half") != half) neighbour!!.with("half", half!!) else null
                        retested(state, from) && !survives() -> null
                        else -> state
                    }
                }

                path.endsWith("_bed") -> when {
                    from != if (state.value("part") == "head") state.facing().inverted else state.facing() -> state
                    neighbour?.block == state.block && neighbour.value("part") != state.value("part") -> state.set("occupied", neighbour.value("occupied") ?: "false")
                    else -> null
                }

                path == "big_dripleaf" -> when {
                    from == Directions.DOWN && !survives() -> null
                    from == Directions.UP && other == "big_dripleaf" -> level.default("big_dripleaf_stem")?.set("facing", state.facing())?.set("waterlogged", state.value("waterlogged") ?: "false") ?: state
                    else -> state
                }

                path in STEM_FRUITS && from == state.facing() && other != STEM_FRUITS[path]!!.second -> level.default(STEM_FRUITS[path]!!.first)?.set("age", 7) ?: state
                path in SNOWY -> if (from == Directions.UP) state.set("snowy", level.has("snow", neighbour)) else state
                path == "note_block" -> if (side) state else state.set("instrument", level.instrument(position))
                path == "jukebox" -> state.set("playlist_mode", level.playlist(position))
                path == "campfire" || path == "soul_campfire" -> if (from == Directions.DOWN) state.set("signal_fire", other == "hay_block") else state
                path == "pale_hanging_moss" -> state.set("tip", level[position + Directions.DOWN].path() != "pale_hanging_moss")
                path == "fire" -> level.fire(position, state)
                path == "soul_fire" -> if (survives()) state else null
                path in SPELEOTHEMS -> {
                    val tip = if (state.value("vertical_direction") == "down") Directions.DOWN else Directions.UP
                    if (side || from == tip.inverted && !survives()) state else state.set("thickness", level.thickness(state, position, tip, state.value("thickness") == "tip_merge"))
                }

                path in GROWING_UP || path in GROWING_DOWN -> level.plant(position, state, from, other)
                path == "bamboo" -> if (from == Directions.UP && other == "bamboo" && neighbour.age() > state.age()) state.set("age", 1) else state
                path == "bamboo_sapling" -> when {
                    !survives() -> null
                    from == Directions.UP && other == "bamboo" -> level.default("bamboo") ?: state
                    else -> state
                }

                path == "bell" -> level.bell(position, state, from, neighbour)
                path.endsWith("_concrete_powder") -> if (level.touchesWater(position)) level.default(path.removeSuffix("_powder")) ?: state else state
                path == "potent_sulfur" -> {
                    val next = level.sulfur(position)
                    val current = state.value("potent_sulfur_state")
                    if (next == "dormant" && current != "erupting" && current != "dormant") level.restartCountdown(position)
                    if (next == "dormant" && current == "erupting") state else state.set("potent_sulfur_state", next)
                }

                path == "vine" -> if (from == Directions.DOWN) state else level.vine(position, state)
                path in MULTIFACE -> when {
                    state.value(name) != "true" || level.attachable(changed, from.inverted) -> state
                    else -> state.set(name, false).takeIf { next -> Directions.VALUES.any { next.value(it.lowerName()) == "true" } }
                }

                path == "beehive" || path == "bee_nest" -> {
                    if (level[changed].path() == "fire") repeat(level.flowerless(position)) { level.float() }
                    state
                }

                path in CORAL_BLOCKS -> state.also { if (level.dry(position)) level.random(CORAL_DRAW) }
                retested(state, from) && !survives() -> null
                live(path) -> state.also { if (state.value("waterlogged") != "true" && level.dry(position)) level.random(CORAL_DRAW) }
                else -> state
            }
        }
    }

    private fun live(path: String) = !path.startsWith("dead_") && (path.endsWith("_coral") || path.endsWith("_coral_fan") || path.endsWith("_coral_wall_fan"))

    private fun Level.dry(position: BlockPosition) = with(BlockPlacement) { Directions.VALUES.none { anyWater(position + it) } }

    private fun Level.default(name: String): BlockState? = registries.block[minecraft(name)]?.states?.default

    private fun BlockState?.age() = with(BlockSurvival) { value("age")?.toIntOrNull() ?: 0 }

    /** Statement 18. */
    private fun Level.carpet(position: BlockPosition, state: BlockState): BlockState? = with(BlockSurvival) {
        if (!BlockSurvival.survives(this@carpet, position, state)) return null
        val bottom = state.value("bottom") == "true"
        val above by lazy { this@carpet[position + Directions.UP] }
        val below = this@carpet[position + Directions.DOWN]
        var next = state
        for (n in HORIZONTAL) {
            val key = n.lowerName()
            var value = if (!attachable(position + n, n.inverted)) "none" else if (bottom) "low" else state.value(key) ?: "none"
            if (value == "low") {
                if (above.path() == "pale_moss_carpet" && above.value(key) != "none" && above.value("bottom") == "false") value = "tall"
                if (!bottom && below.path() == "pale_moss_carpet" && below.value(key) == "none") value = "none"
            }
            next = next.with(key, value) ?: next
        }
        return next.takeIf { bottom || HORIZONTAL.any { n -> it.value(n.lowerName()) != "none" } }
    }

    /** Statements 19 to 22. */
    private fun Level.wire(position: BlockPosition, state: BlockState, from: Directions, neighbour: BlockState?): BlockState? = with(BlockSurvival) {
        with(BlockPlacement) {
            fun connected(wire: BlockState, n: Directions) = wire.value(n.lowerName()) != "none"
            when (from) {
                Directions.DOWN -> state.takeIf { sturdy(neighbour, position + from, Directions.UP) || neighbour.path() == "hopper" }
                Directions.UP -> wire(state, position, false).let { raw -> if (HORIZONTAL.none { connected(state, it) || connected(raw, it) }) raw else wire(state, position) }
                else -> {
                    val value = wireSide(position, from)
                    if ((value != "none") == connected(state, from) && !HORIZONTAL.all { connected(state, it) }) state.with(from.lowerName(), value) ?: state else wire(state, position)
                }
            }
        }
    }

    /** Statements 23 and 24. */
    private fun Level.chest(state: BlockState, from: Directions, neighbour: BlockState?): BlockState = with(BlockSurvival) {
        fun connected(chest: BlockState) = clockwise(chest.facing()).let { if (chest.value("type") == "left") it else it.inverted }
        val copper = state.path().endsWith("copper_chest")
        val type = neighbour.value("type")
        val pairs = if (copper) has("copper_chests", neighbour) && type != null else neighbour?.block == state.block
        if (!pairs || from.axis == Axes.Y) return if (connected(state) == from) state.with("type", "single") ?: state else state
        var result = state
        if (state.value("type") == "single" && type != "single" && neighbour!!.facing() == state.facing() && connected(neighbour) == from.inverted) result = state.with("type", if (type == "left") "right" else "left") ?: state
        if (!copper || result.value("type") == "single" || connected(result) != from) return result
        return result.properties.keys.fold(neighbour!!.block.states.default) { next, property -> next.with(property.name, result.value(property.name)!!) ?: next }
    }

    /** Statement 35. */
    private fun Level.fire(position: BlockPosition, state: BlockState): BlockState? = with(BlockSurvival) {
        if (!BlockSurvival.survives(this@fire, position, state)) return null
        val below = position + Directions.DOWN
        if (has("soul_fire_base_blocks", this@fire[below])) return default("soul_fire") ?: state
        val grounded = flammable(this@fire[below]) || sturdy(below, Directions.UP)
        return FIRE_FACES.fold(state) { next, face -> next.with(face.lowerName(), !grounded && flammable(this@fire[position + face])) ?: next }
    }

    /** Statement 37. */
    private fun Level.plant(position: BlockPosition, state: BlockState, from: Directions, other: String): BlockState = with(BlockSurvival) {
        val path = state.path()
        val head = GROWING_UP[path] ?: GROWING_DOWN[path]!!
        val body = "${head}_plant"
        val growth = if (path in GROWING_UP) Directions.UP else Directions.DOWN
        fun plant(name: String) = name == head || name == body
        fun berries(next: BlockState?) = next?.let { it.with("berries", state.value("berries") ?: return@let it) ?: it } ?: state
        return when {
            path == body -> if (from == growth && !plant(other)) berries(default(head)?.with("age", random(HEAD_AGE))) else state
            from == growth.inverted && BlockSurvival.survives(this@plant, position, state) && plant(this@plant[position + growth].path()) -> berries(default(body))
            from == growth && plant(other) -> berries(default(body))
            else -> state
        }
    }

    /** Statement 39. */
    private fun Level.bell(position: BlockPosition, state: BlockState, from: Directions, neighbour: BlockState?): BlockState? = with(BlockSurvival) {
        val attachment = state.value("attachment")
        val facing = state.facing()
        val attached = when (attachment) {
            "floor" -> Directions.DOWN
            "ceiling" -> Directions.UP
            else -> facing
        }
        val changed = position + from
        return when {
            from == attached && attachment != "double_wall" && !BlockSurvival.survives(this@bell, position, state) -> null
            from.axis != facing.axis -> state
            attachment == "double_wall" && !sturdy(neighbour, changed, from) -> state.with("attachment", "single_wall")?.with("facing", from.inverted) ?: state
            attachment == "single_wall" && from == facing.inverted && sturdy(neighbour, changed, facing) -> state.with("attachment", "double_wall") ?: state
            else -> state
        }
    }

    /** The updates of statement 8 for the wire [wire] at [position]: target, direction, changed position and its state. */
    private inline fun indirect(world: World, position: BlockPosition, wire: BlockState?, request: (BlockPosition, Directions, BlockPosition, BlockState?) -> Unit) = with(BlockSurvival) {
        if (wire.path() != "redstone_wire") return
        for (n in HORIZONTAL) {
            if (wire.value(n.lowerName()) == "none" || world[position + n].path() == "redstone_wire") continue
            for (vertical in arrayOf(Directions.DOWN, Directions.UP)) {
                if (world[position + n + vertical].path() == "redstone_wire") request(position + n + vertical, n.inverted, position + vertical, world[position + vertical])
            }
        }
    }

    /** Skipped when the column of [changed] or [target] was loaded after revision [since]. */
    private fun request(world: World, target: BlockPosition, from: Directions, changed: BlockPosition, state: BlockState?, depth: Int, since: Int) {
        val updater = world.neighborShapeUpdater ?: return
        val chunks = world.chunks
        if ((chunks[changed.chunkPosition]?.loaded ?: return) > since || (chunks[target.chunkPosition]?.loaded ?: return) > since) return
        val chain = chain.get()
        if (chain[1] >= CHAIN_LIMIT) return
        chain[1]++
        chain[0]++
        try {
            updater(world, target, from, changed, state, depth)
        } finally {
            if (--chain[0] == 0) chain[1] = 0
        }
    }

    /** The indirect updates of [state] at [position] (statement 8). */
    fun indirect(world: World, position: BlockPosition, state: BlockState?, depth: Int = World.MAX_NEIGHBOR_UPDATE_DEPTH - 1, since: Int = world.chunks.revision) {
        indirect(world, position, state) { target, from, changed, captured -> request(world, target, from, changed, captured, depth, since) }
    }

    /** The direct updates of the six neighbours of [position], which now holds [state], in the direction order. */
    fun direct(world: World, position: BlockPosition, state: BlockState?, depth: Int = World.MAX_NEIGHBOR_UPDATE_DEPTH - 1, since: Int = world.chunks.revision) {
        for (direction in ORDER) request(world, position + direction, direction.inverted, position, state, depth, since)
    }

    /** The three phases after a write of [new] over [old] at [position] (block/client-prediction 23). */
    fun run(world: World, position: BlockPosition, old: BlockState?, new: BlockState?, depth: Int = World.MAX_NEIGHBOR_UPDATE_DEPTH - 1, since: Int = world.chunks.revision) {
        indirect(world, position, old, depth, since)
        direct(world, position, new, depth, since)
        indirect(world, position, new, depth, since)
    }

    /** [state] updated against its six neighbours in the direction order, as a moving piston's finish does (block/entities, Piston); null for air. */
    fun settle(world: World, position: BlockPosition, state: BlockState): BlockState? {
        val level = WorldLevel(world)
        return ORDER.fold(state as BlockState?) { next, direction -> next?.let { update(level, position, it, direction, world[position + direction]) } }
    }

    /** The client's neighbour shape updater: a changed non-air result is written with further updates (statement 3). */
    val UPDATER: (World, BlockPosition, Directions, BlockPosition, BlockState?, Int) -> Unit = { world, target, from, _, neighbour, depth ->
        val current = world[target]
        val result = current?.let { update(WorldLevel(world), target, it, from, neighbour) }
        if (result != null && result != current) world.setBlock(target, result, updateNeighbors = true, neighborDepth = depth)
    }
}
