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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.SculkSensorBlockEntity
import org.libreblock.data.entities.block.CalibratedSculkSensorBlockEntity
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.entities.block.container.CrafterBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.entities.block.container.storage.TrappedChestBlockEntity
import org.libreblock.data.entities.block.jukebox.JukeboxBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Cat
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import kotlin.math.floor
import kotlin.math.min

/** The analog output a comparator reads behind it, see spec `other/gaps-5` statements 9 to 12 and the Analog table. */
object AnalogOutputs {
    const val STACK_CAP = 99
    const val SCALE = 14
    private val CHESTS = setOf("chest", "trapped_chest")
    private val CONTAINERS = setOf("barrel", "dispenser", "dropper", "hopper", "furnace", "smoker", "blast_furnace", "brewing_stand")
    private val COMMAND_BLOCKS = setOf("command_block", "chain_command_block", "repeating_command_block")
    private val ZERO = setOf("creaking_heart", "chiseled_bookshelf", "detector_rail", "cauldron")
    private val POSES = listOf("standing", "sitting", "running", "star")

    /** What the levels read of the client level besides its block states. */
    interface Level : BlockPlacement.Level {
        /** The client lookup of `block/entities`. */
        override fun blockEntity(position: BlockPosition): BlockEntity? = null

        /** Every entity whose box strictly overlaps [box]. */
        fun entities(box: AABB): List<Entity> = emptyList()
    }

    open class WorldLevel(world: World) : BlockPlacement.WorldLevel(world), Level {
        override fun blockEntity(position: BlockPosition) = world.getBlockEntity(position)
        override fun entities(box: AABB) = world.entities.filter { !it.removed && it.physics.aabb?.intersects(box) == true }
    }

    fun cube(position: BlockPosition) = AABB(position.x.toDouble(), position.y.toDouble(), position.z.toDouble(), position.x + 1.0, position.y + 1.0, position.z + 1.0)

    /** Statement 10 over [slots] slots holding [stacks] as count and maximum stack size. */
    fun fill(slots: Int, stacks: List<Pair<Int, Int>>): Int {
        var fill = 0.0f
        for ((count, maximum) in stacks) fill += count.toFloat() / min(STACK_CAP, maximum).toFloat()
        fill /= slots.toFloat()
        return floor(fill * SCALE).toInt() + if (fill > 0.0f) 1 else 0
    }

    fun fill(slots: List<ItemStack?>?): Int {
        if (slots == null) return 0
        return fill(slots.size, slots.filterNotNull().map { Pair(it.count, ItemData.maxStackSize(it)) })
    }

    fun lectern(page: Int, pages: Int, readable: Boolean): Int {
        val progress = if (pages > 1) page.toFloat() / (pages - 1.0f) else 1.0f
        return floor(progress * SCALE).toInt() + if (readable) 1 else 0
    }

    fun anchor(charges: Int) = floor(charges.toFloat() / 4.0f * 15.0f).toInt()

    fun cake(bites: Int) = (7 - bites) * 2

    private fun Level.blocked(position: BlockPosition): Boolean {
        val above = position + Directions.UP
        return with(BlockSurvival) { conductor(this@blocked[above], above) } || entities(cube(above)).any { it is Cat && it.isSitting }
    }

    private fun Level.chest(position: BlockPosition, state: BlockState): ChestBlockEntity? = with(BlockSurvival) {
        val entity = blockEntity(position) as? ChestBlockEntity ?: return null
        return entity.takeIf { (it is TrappedChestBlockEntity) == (state.path() == "trapped_chest") }
    }

    /** Statement 11. */
    private fun Level.chestSlots(position: BlockPosition, state: BlockState): List<ItemStack?>? = with(BlockSurvival) {
        val own = chest(position, state) ?: return null
        if (blocked(position)) return null
        val type = state.value("type")
        if (type == "single") return own.items.asList()
        val side = clockwise(state.facing()).let { if (type == "left") it else it.inverted }
        val partner = this@chestSlots[position + side]
        if (partner == null || partner.block != state.block || partner.value("type").let { it == "single" || it == type } || partner.facing() != state.facing()) return own.items.asList()
        if (blocked(position + side)) return null
        val other = chest(position + side, partner) ?: return own.items.asList()
        return if (type == "right") own.items.asList() + other.items else other.items.asList() + own.items
    }

    /** The analog level of [state] at [position], or null when the block has no analog output (statement 9). */
    fun Level.analog(position: BlockPosition, state: BlockState): Int? = with(BlockSurvival) {
        val path = state.path()
        fun int(name: String) = state.value(name)?.toIntOrNull() ?: 0
        fun flag(name: String) = if (state.value(name) == "true") BlockSignals.FULL else 0
        return when {
            path in CHESTS || path.endsWith("copper_chest") -> fill(chestSlots(position, state))
            path in CONTAINERS || path.endsWith("shulker_box") -> fill((blockEntity(position) as? ContainerBlockEntity)?.items?.asList())
            path == "decorated_pot" -> fill((blockEntity(position) as? DecoratedPotBlockEntity)?.let { listOf(it.item) })
            path == "crafter" -> (blockEntity(position) as? CrafterBlockEntity)?.let { crafter -> crafter.items.indices.count { crafter.items[it] != null || it in crafter.disabledSlots } } ?: 0
            path == "jukebox" -> (blockEntity(position) as? JukeboxBlockEntity)?.item?.let { JukeboxSong.comparatorOutput(it, registries) } ?: 0
            path == "lectern" -> if (state.value("has_book") != "true") 0 else (blockEntity(position) as? LecternBlockEntity)?.let { lectern(it.page, it.pages, it.readable) } ?: 0
            path in COMMAND_BLOCKS -> (blockEntity(position) as? CommandBlockEntity)?.successCount ?: 0
            path == "sculk_sensor" || path == "calibrated_sculk_sensor" -> if (state.value("sculk_sensor_phase") != "active") 0 else when (val entity = blockEntity(position)) {
                is SculkSensorBlockEntity -> entity.lastVibrationFrequency
                is CalibratedSculkSensorBlockEntity -> entity.lastVibrationFrequency
                else -> 0
            }

            path in ZERO || path.endsWith("_shelf") -> 0
            path == "cake" -> cake(int("bites"))
            path == "candle_cake" || path.endsWith("_candle_cake") -> SCALE
            path == "composter" || path == "water_cauldron" || path == "powder_snow_cauldron" -> int("level")
            path == "lava_cauldron" -> 3
            path == "end_portal_frame" -> flag("eye")
            path == "respawn_anchor" -> anchor(int("charges"))
            path == "beehive" || path == "bee_nest" -> int("honey_level")
            path.endsWith("copper_bulb") -> flag("lit")
            path.endsWith("copper_golem_statue") -> POSES.indexOf(state.value("copper_golem_pose")) + 1
            else -> null
        }
    }
}
