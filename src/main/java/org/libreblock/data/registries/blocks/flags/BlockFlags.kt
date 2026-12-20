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

package org.libreblock.data.registries.blocks.flags

import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.MovingPiston
import org.libreblock.data.registries.blocks.shapes.Rule
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.StateProperties
import org.libreblock.data.registries.blocks.shapes.int
import org.libreblock.data.registries.blocks.shapes.bool
import org.libreblock.data.registries.blocks.shapes.str
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.materials.PushReactions
import org.libreblock.data.registries.shapes.ShapeInterner
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.util.KUtil.toResourceLocation

/** Per-block columns and rules of spec `block/state-flags`. */
class BlockFlagData(
    val rule: StateFlags.Rule,
    val map: Int,
    val mapSecond: Int? = null,
    val mapBy: MapBy? = null,
    val push: PushReactions,
    val lava: Boolean,
    val ignite: Int,
    val burn: Int,
    val item: ResourceLocation?,
    val pick: ResourceLocation?,
    val dynamicPick: Boolean = false,
) {
    fun mapColor(properties: StateProperties): Int {
        val second = mapSecond ?: return map
        if (mapBy == MapBy.WET) return if (properties.str("waterlogged") == "true") map else second
        val secondValue = when (mapBy) {
            MapBy.AXIS -> properties.str("axis") != "y"
            MapBy.BED -> properties.str("part") == "head"
            MapBy.AGE -> properties.int("age") >= 6
            MapBy.WET -> false
            null -> false
        }
        return if (secondValue) second else map
    }

    fun fireOdds(properties: StateProperties): Pair<Int, Int> = if (properties.str("waterlogged") == "true") 0 to 0 else ignite to burn

    enum class MapBy { AXIS, BED, AGE, WET }
}

enum class FluidKind { NONE, WATER, LAVA, OTHER }

enum class PushResult { MOVE, DESTROY, BLOCK }

data class FluidContent(
    val kind: FluidKind,
    val source: Boolean,
    val level: Int,
    val falling: Boolean,
    val fluid: ResourceLocation? = null,
) {
    val empty get() = kind == FluidKind.NONE
    val blockLevel get() = if (source) 0 else 8 - level + if (falling) 8 else 0

    fun sameFluid(other: FluidContent): Boolean = kind == other.kind && (kind != FluidKind.OTHER || fluid == other.fluid)

    companion object {
        val EMPTY = FluidContent(FluidKind.NONE, false, 0, false)
        val WATER_SOURCE = FluidContent(FluidKind.WATER, true, 8, false)

        fun resolve(block: ResourceLocation, properties: StateProperties): FluidContent {
            val kind = when (block.path) {
                "water" -> FluidKind.WATER
                "lava" -> FluidKind.LAVA
                else -> return EMPTY
            }
            val level = properties.int("level")
            return when {
                level == 0 -> FluidContent(kind, true, 8, false)
                level < 8 -> FluidContent(kind, false, 8 - level, false)
                else -> FluidContent(kind, false, 8, true)
            }
        }
    }
}

object BlockFlags {
    private val FILE = libreblock("blocks/flags.json")
    private val POWDER_SNOW_BUCKET = minecraft("powder_snow_bucket")

    val blocks: Map<ResourceLocation, BlockFlagData> by lazy {
        IntegratedAssets.DEFAULT[FILE].readJson<Map<String, Map<String, Any>>>().entries.associate { (id, data) ->
            id.toResourceLocation() to data.data()
        }
    }

    private val placing: Map<ResourceLocation, ResourceLocation> by lazy {
        blocks.entries.mapNotNull { (block, data) -> data.item?.takeIf { it !in blocks && it != POWDER_SNOW_BUCKET }?.let { it to block } }.toMap()
    }

    operator fun get(block: ResourceLocation) = if (IntegratedAssets.DEFAULT.loaded) blocks[block] else null

    /** The block registered for [item] when no block has the item's id (block/state-flags, Item), such as `minecraft:redstone_wire` for `minecraft:redstone`. */
    fun placing(item: ResourceLocation) = if (IntegratedAssets.DEFAULT.loaded) placing[item] else null

    fun rule(block: ResourceLocation): StateFlags.Rule = blocks[block]?.rule ?: throw IllegalArgumentException("Unknown block flags: $block")

    fun lightUpdate(previous: StateFlags?, next: StateFlags?, previousLuminance: Int, luminance: Int): Boolean {
        if (previousLuminance != luminance) return true
        if (previous == null || next == null) return previous != next
        return previous.damp != next.damp || previous.lightShape || next.lightShape
    }

    fun pushResult(block: ResourceLocation, properties: StateProperties, destroyTime: Float, hasBlockEntity: Boolean, direction: Directions, moveDirection: Directions? = direction): PushResult {
        val data = blocks[block] ?: return PushResult.BLOCK
        if (data.rule == StateFlags.Rule.AIR) return PushResult.MOVE
        if (data.rule == StateFlags.Rule.PISTON) return if (properties.bool("extended")) PushResult.BLOCK else PushResult.MOVE
        if (destroyTime == -1.0f) return PushResult.BLOCK
        return when (data.push) {
            PushReactions.BLOCK -> PushResult.BLOCK
            PushReactions.DESTROY -> PushResult.DESTROY
            PushReactions.PUSH_ONLY -> if (moveDirection == direction) PushResult.MOVE else PushResult.BLOCK
            PushReactions.NORMAL -> if (hasBlockEntity) PushResult.BLOCK else PushResult.MOVE
        }
    }

    fun state(block: ResourceLocation, properties: StateProperties, lid: Double = 0.0, moving: MovingPiston? = null, closed: Boolean = lid <= 0.0): StateFlags? {
        if (!IntegratedAssets.DEFAULT.loaded || block !in blocks) return null
        val shape = BlockShapes[block] ?: return null
        val context = ShapeContext(lid = lid, closed = closed, movingPiston = moving)
        val shared = lid == 0.0 && moving == null // the states' own flags; lids and moving pistons take any value
        fun Shape?.static() = if (shared) ShapeInterner.intern(this) else this
        return StateFlags.of(
            block = block,
            properties = properties,
            occlusion = shape.occlusion(properties).static(),
            outline = shape.outline(properties, BlockPosition.EMPTY, context, offset = false).static(),
            collision = shape.collision(properties, BlockPosition.EMPTY, context, offset = false).static(),
            lightShape = shape.lightShape(properties),
            lid = lid,
            closed = closed,
        )
    }

    /** The state flags at a position, taking the live shulker box or moving piston block entity into account. */
    fun live(state: BlockState?, entity: BlockEntity?): StateFlags? {
        if (state == null) return null
        return when (BlockShapes[state.block.identifier]?.rule) {
            Rule.SHULKER -> (entity as? ShulkerBoxBlockEntity)?.liveFlags(state) ?: state.stateFlags
            Rule.MOVING_PISTON -> (entity as? PistonBlockEntity)?.liveFlags(state) ?: state.stateFlags
            else -> state.stateFlags
        }
    }

    /** Whether the flags of [state] depend on its block entity. */
    private fun isLive(state: BlockState) = when (BlockShapes[state.block.identifier]?.rule) {
        Rule.SHULKER, Rule.MOVING_PISTON -> true
        else -> false
    }

    /** [live] for [state] at [position] in [world], looking the block entity up only for states whose flags depend on it. */
    fun live(world: World, position: BlockPosition, state: BlockState?): StateFlags? {
        if (state == null) return null
        return if (isLive(state)) live(state, world.getBlockEntityOrNull(position)) else state.stateFlags
    }

    /** Whether [state] at [position] in [world] has a full collision cube, by its live flags or, without flags, by the state's own collision. */
    fun full(world: World, position: BlockPosition, state: BlockState): Boolean = live(world, position, state)?.full ?: (BlockStateFlags.FULL_COLLISION in state.flags)

    private fun Map<String, Any>.data(): BlockFlagData {
        val fire = this["fire"] as List<*>?
        val map = this["map"]
        val mapFirst = when (map) {
            is Number -> map.toInt()
            is List<*> -> (map[0] as Number).toInt()
            else -> 0
        }
        val pick = this["pick"]?.toString()
        return BlockFlagData(
            rule = StateFlags.Rule.of(this["rule"].toString()),
            map = mapFirst,
            mapSecond = (map as? List<*>)?.getOrNull(1)?.let { (it as Number).toInt() },
            mapBy = this["map_by"]?.toString()?.let { BlockFlagData.MapBy.valueOf(it.uppercase()) },
            push = when (this["push"]) {
                "P" -> PushReactions.PUSH_ONLY
                "D" -> PushReactions.DESTROY
                "B" -> PushReactions.BLOCK
                else -> PushReactions.NORMAL
            },
            lava = this["lava"] == true,
            ignite = (fire?.get(0) as Number?)?.toInt() ?: 0,
            burn = (fire?.get(1) as Number?)?.toInt() ?: 0,
            item = this["item"]?.toString()?.toResourceLocation(),
            pick = pick?.takeUnless { it == "dynamic" }?.toResourceLocation(),
            dynamicPick = pick == "dynamic",
        )
    }
}
