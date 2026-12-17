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

package org.libreblock.data.registries.blocks.signals

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.placement.BlockPlacement.Level
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.world.positions.BlockPosition
import kotlin.math.max

/** The signal a block state sends toward each side and the queries built on it, see spec `block/signals-pushable` Part A. */
object BlockSignals {
    const val FULL = 15
    val ORDER = arrayOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)
    private val DIODES = setOf("repeater", "comparator")
    private val BACK = DIODES + "observer"
    private val LEVELS = setOf("redstone_wire", "light_weighted_pressure_plate", "heavy_weighted_pressure_plate", "sculk_sensor", "calibrated_sculk_sensor", "target", "daylight_detector")
    private val UNDIRECTED = setOf("target", "daylight_detector", "redstone_block", "jukebox", "test_block")
    private val SOURCES = setOf(
        "redstone_wire", "redstone_torch", "redstone_wall_torch", "repeater", "comparator", "observer", "lever", "detector_rail", "tripwire_hook", "lectern", "trapped_chest",
        "sculk_sensor", "calibrated_sculk_sensor", "target", "daylight_detector", "redstone_block", "jukebox",
    )

    /** Whether the block with [path] is a signal source (Emitters table, Source column). */
    fun source(path: String) = path in SOURCES || path.endsWith("_pressure_plate") || path.endsWith("_button") || path.endsWith("lightning_rod")

    /** The level L of the emitter [state] at [position] (statements 3 and 12 to 15). */
    fun Level.level(state: BlockState?, position: BlockPosition): Int = with(BlockSurvival) {
        val path = state.path()
        fun flag(name: String) = if (state.value(name) == "true") FULL else 0
        return when {
            path == "redstone_block" -> FULL
            path == "redstone_torch" || path == "redstone_wall_torch" -> flag("lit")
            path == "comparator" -> if (state.value("powered") == "true") comparatorOutput(position) else 0
            path == "jukebox" -> if (songSet(position)) FULL else 0
            path == "test_block" -> if (state.value("mode") == "start" && testPowered(position)) FULL else 0
            path == "trapped_chest" -> 0
            path in LEVELS -> state.value("power")?.toIntOrNull() ?: 0
            source(path) -> flag("powered")
            else -> 0
        }
    }

    /** Whether the wire [wire] at [position] connects toward the horizontal [side] for its output (statement 11). */
    private fun Level.connects(wire: BlockState, position: BlockPosition, side: Directions): Boolean = with(BlockSurvival) {
        with(BlockPlacement) {
            fun unconnected(state: BlockState) = HORIZONTAL.all { state.value(it.lowerName()) == "none" }
            if (unconnected(wire) && unconnected(wire(wire, position, false))) return false
            wire(wire, position).value(side.lowerName()) != "none"
        }
    }

    /** The weak output of the block at [position] toward its side [toward], or its direct output when [direct] (statements 2 and 3). */
    fun Level.output(position: BlockPosition, toward: Directions, direct: Boolean): Int = with(BlockSurvival) {
        val state = this@output[position] ?: return 0
        val level = level(state, position)
        if (level == 0) return 0
        val path = state.path()
        val back = state.facing().inverted
        val sends = when {
            path == "redstone_wire" -> toward == Directions.DOWN || toward != Directions.UP && connects(state, position, toward)
            path == "redstone_torch" -> if (direct) toward == Directions.UP else toward != Directions.DOWN
            path == "redstone_wall_torch" -> if (direct) toward == Directions.UP else toward != back
            path in BACK -> toward == back
            path in UNDIRECTED -> !direct
            path == "calibrated_sculk_sensor" -> if (direct) toward == Directions.DOWN else toward != back
            path == "lever" || path.endsWith("_button") -> !direct || toward == when (state.value("face")) {
                "floor" -> Directions.DOWN
                "ceiling" -> Directions.UP
                else -> back
            }

            path == "tripwire_hook" || path.endsWith("lightning_rod") -> !direct || toward == back
            else -> !direct || toward == Directions.DOWN
        }
        return if (sends) level else 0
    }

    /** Direct input of [position] (statement 5). */
    fun Level.directInput(position: BlockPosition): Int {
        var input = 0
        for (side in ORDER) {
            input = max(input, output(position + side, side.inverted, true))
            if (input >= FULL) break
        }
        return input
    }

    /** The signal from the neighbour on [side] of [position] into it (statement 6). */
    fun Level.signal(position: BlockPosition, side: Directions): Int {
        val neighbour = position + side
        val weak = output(neighbour, side.inverted, false)
        return if (with(BlockSurvival) { conductor(this@signal[neighbour], neighbour) }) max(weak, directInput(neighbour)) else weak
    }

    /** Neighbour signal at [position] (statement 7). */
    fun Level.hasSignal(position: BlockPosition): Boolean = ORDER.any { signal(position, it) > 0 }

    /** Best neighbour signal at [position] (statement 8). */
    fun Level.bestSignal(position: BlockPosition): Int {
        var best = 0
        for (side in ORDER) {
            val signal = signal(position, side)
            if (signal >= FULL) return FULL
            best = max(best, signal)
        }
        return best
    }

    /** Own-or-neighbour signal at [position] (statement 9). */
    fun Level.ownSignal(position: BlockPosition): Int = with(BlockSurvival) {
        val state = this@ownSignal[position]
        max(bestSignal(position), if (source(state.path())) level(state, position) else 0)
    }

    /** Side input level of the block at [position] toward its side [toward] (statement 10); [diodes]: the diode-only form. */
    fun Level.sideInput(position: BlockPosition, toward: Directions, diodes: Boolean): Int = with(BlockSurvival) {
        val state = this@sideInput[position]
        val path = state.path()
        return when {
            diodes -> if (path in DIODES) output(position, toward, true) else 0
            path == "redstone_block" -> FULL
            path == "redstone_wire" -> level(state, position)
            source(path) -> output(position, toward, true)
            else -> 0
        }
    }
}
