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

import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.ComparatorBlockEntity
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.signals.AnalogOutputs.analog
import org.libreblock.data.registries.blocks.signals.BlockSignals.sideInput
import org.libreblock.data.registries.blocks.signals.BlockSignals.signal
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.max

/** What a local comparator use recomputes, see spec `other/gaps-5` Part 1. */
object ComparatorSignals {
    val CLICK = minecraft("block.comparator.click")
    val REDSTONE_EXPERIMENTS = minecraft("redstone_experiments")
    const val VOLUME = 0.3f
    const val ORIENTATIONS = 48

    interface Level : AnalogOutputs.Level {
        /** Whether the redstone experiments feature is enabled. */
        val experiments: Boolean get() = false

        /** A local write with flags 2. */
        fun write(position: BlockPosition, state: BlockState)

        /** Replaces the stored output of the comparator entity at [position] and returns the old one, 0 when none is found (statement 3). */
        fun store(position: BlockPosition, output: Int): Int
    }

    open class WorldLevel(world: World) : AnalogOutputs.WorldLevel(world), Level {
        override val experiments get() = world.session.features.contains(REDSTONE_EXPERIMENTS)

        override fun write(position: BlockPosition, state: BlockState) {
            world[position] = state
        }

        override fun store(position: BlockPosition, output: Int): Int {
            val entity = world.getBlockEntity(position) as? ComparatorBlockEntity ?: return 0
            return entity.outputSignal.also { entity.outputSignal = output }
        }
    }

    /** Statement 5.5. */
    fun frame(rotation: Int, empty: Boolean) = if (empty) 0 else rotation.rem(8) + 1

    private fun Level.frame(position: BlockPosition, facing: Directions): Int? {
        val frame = entities(AnalogOutputs.cube(position)).filterIsInstance<ItemFrame>().filter { it.facing == facing }.singleOrNull() ?: return null
        return frame(frame.itemRotation, frame.item == null)
    }

    /** Statement 5. */
    fun Level.input(position: BlockPosition, state: BlockState): Int = with(BlockSurvival) {
        val facing = state.facing()
        val near = position + facing
        val block = this@input[near]
        var signal = signal(position, facing)
        if (signal < BlockSignals.FULL && block.path() == "redstone_wire") signal = max(signal, block.value("power")?.toIntOrNull() ?: 0)
        block?.let { analog(near, it) }?.let { return it }
        if (signal >= BlockSignals.FULL || !conductor(block, near)) return signal
        val far = near + facing
        return listOfNotNull(this@input[far]?.let { analog(far, it) }, frame(far, facing)).maxOrNull() ?: signal
    }

    /** Statement 6. */
    fun Level.side(position: BlockPosition, state: BlockState): Int = with(BlockSurvival) {
        val side = clockwise(state.facing())
        max(sideInput(position + side, side.inverted, false), sideInput(position + side.inverted, side, false))
    }

    /** Statement 7. */
    fun output(input: Int, side: Int, subtract: Boolean) = when {
        input == 0 || side > input -> 0
        subtract -> input - side
        else -> input
    }

    /** Statement 8. */
    fun on(input: Int, side: Int, subtract: Boolean) = input != 0 && (input > side || input == side && !subtract)

    /** Statement 3. */
    fun Level.refresh(position: BlockPosition, state: BlockState) = with(BlockSurvival) {
        val subtract = state.value("mode") == "subtract"
        val input = input(position, state)
        val side = side(position, state)
        val output = output(input, side, subtract)
        if (store(position, output) == output && subtract) return
        val on = on(input, side, subtract)
        if ((state.value("powered") == "true") != on) state.with("powered", on)?.let { write(position, it) }
        if (experiments) random(ORIENTATIONS)
    }

    /** Statement 2.1; null when [state] has no mode. */
    fun cycle(state: BlockState): BlockState? = with(BlockSurvival) { state.with("mode", if (state.value("mode") == "compare") "subtract" else "compare") }

    /** Statement 2.3 and 2.4 with the state [next] of [cycle]. */
    fun Level.apply(position: BlockPosition, next: BlockState) = with(BlockSurvival) {
        write(position, next)
        if (this@apply[position].path() == "comparator") refresh(position, next)
    }

    fun pitch(state: BlockState) = with(BlockSurvival) { if (state.value("mode") == "subtract") 0.55f else 0.5f }

    /** Statements 1 and 2: whether the use with [hand] is a swing success, else it passes. */
    fun use(session: PlaySession, position: BlockPosition, state: BlockState, hand: Hands): Boolean {
        if (hand != Hands.MAIN || !session.player.abilities.mayBuild) return false
        val next = cycle(state) ?: return false
        val seed = session.world.soundSeeds.nextLong()
        session.world.audio?.playLevel(CLICK, position.center, SoundCategories.BLOCK, VOLUME, pitch(next), seed = seed)
        WorldLevel(session.world).apply(position, next)
        return true
    }
}
