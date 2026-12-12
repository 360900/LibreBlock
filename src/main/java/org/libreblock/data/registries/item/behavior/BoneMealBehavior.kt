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

package org.libreblock.data.registries.item.behavior

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FaceShape
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.air.AirBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.BlockPredicates.inside
import org.libreblock.data.registries.item.behavior.BlockPredicates.isIn
import org.libreblock.data.registries.item.behavior.BlockPredicates.value
import org.libreblock.data.world.positions.BlockPosition

/** `minecraft:bone_meal` block use: item/use-gaps statements 11 to 15 with the bone meal table. */
object BoneMealBehavior {
    private const val BAMBOO_LIMIT = 16
    private const val PITCHER_LIGHT = 8
    private val SUPPORTS_VEGETATION = minecraft("supports_vegetation")
    private val SUPPORTS_DRY_VEGETATION = minecraft("supports_dry_vegetation")
    private val NYLIUM = minecraft("nylium")
    private val CORAL_BLOCKS = minecraft("coral_blocks")
    private val HORIZONTAL = arrayOf(Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST)
    private val SIDES = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)
    private val NEVER = setOf(
        "oak_sapling", "spruce_sapling", "birch_sapling", "jungle_sapling", "acacia_sapling", "cherry_sapling", "dark_oak_sapling", "pale_oak_sapling", "poplar_sapling",
        "azalea", "flowering_azalea", "brown_mushroom", "red_mushroom",
    )
    private val ALWAYS = setOf("short_dry_grass", "sunflower", "lilac", "rose_bush", "peony", "pink_petals", "wildflowers", "torchflower_crop")
    private val AGES = mapOf("wheat" to 7, "carrots" to 7, "potatoes" to 7, "beetroots" to 3, "cocoa" to 2, "sweet_berry_bush" to 3, "shelf_mushroom" to 1)

    /** The 66 bonemealable blocks (statement 11). */
    val BONEMEALABLE: Set<String> = NEVER + ALWAYS + AGES.keys + setOf(
        "mangrove_propagule", "mangrove_leaves", "rooted_dirt", "grass_block", "crimson_nylium", "warped_nylium", "bamboo_sapling", "moss_block", "pale_moss_block",
        "short_grass", "fern", "bush", "red_shrub", "firefly_bush", "tall_dry_grass", "pumpkin_stem", "melon_stem", "cave_vines", "cave_vines_plant",
        "crimson_fungus", "warped_fungus", "netherrack", "seagrass", "sea_pickle", "kelp", "twisting_vines", "weeping_vines", "kelp_plant", "twisting_vines_plant",
        "weeping_vines_plant", "big_dripleaf", "big_dripleaf_stem", "small_dripleaf", "pitcher_crop", "bamboo", "pale_hanging_moss", "pale_moss_carpet", "glow_lichen",
    )

    /** The bonemealable blocks that spread to their neighbours (statement 11); all others grow in place. */
    val SPREADING = setOf("grass_block", "crimson_nylium", "warped_nylium", "netherrack", "moss_block", "pale_moss_block")

    /** Statement 12: whether bone meal used on [face] of [position] succeeds. */
    fun use(level: BlockPredicates.Level, position: BlockPosition, face: Directions): Boolean {
        val state = level[position]
        if (state != null && valid(level, position, state)) return true
        return state?.stateFlags?.isFaceSturdy(face) == true && fullWater(level[position + face])
    }

    fun isAir(state: BlockState?) = state == null || state.block is AirBlock

    fun isWater(state: BlockState?) = state?.block?.identifier == WATER

    /** A water block of fluid amount 8: `level` 0 or 8 to 15 (statement 12.2). */
    fun fullWater(state: BlockState?) = isWater(state) && state!!.value("level")?.toInt()?.let { it == 0 || it >= 8 } == true

    private fun BlockState?.path() = this?.block?.identifier?.takeIf { it.namespace == "minecraft" }?.path

    private fun BlockState.int(name: String) = value(name)?.toIntOrNull() ?: 0
    private fun BlockState.bool(name: String) = value(name) == "true"

    /** The client condition of the bone meal table for [state] at [position]. */
    fun valid(level: BlockPredicates.Level, position: BlockPosition, state: BlockState): Boolean {
        val path = state.path() ?: return false
        val above = position + Directions.UP
        val below = position + Directions.DOWN
        fun airInside(at: BlockPosition) = isAir(level[at]) && level.inside(at.y)
        return when (path) {
            in NEVER -> false
            in ALWAYS -> true
            in AGES -> state.int("age") < AGES[path]!!
            "mangrove_propagule" -> !state.bool("hanging") || state.int("age") != 4
            "mangrove_leaves" -> isAir(level[below])
            "rooted_dirt", "weeping_vines" -> airInside(below)
            "grass_block", "crimson_nylium", "warped_nylium", "bamboo_sapling", "twisting_vines" -> airInside(above)
            "moss_block", "pale_moss_block" -> isAir(level[above])
            "short_grass", "fern" -> level.isIn(SUPPORTS_VEGETATION, level[below]) && airInside(above)
            "bush", "red_shrub", "firefly_bush" -> HORIZONTAL.any { isAir(level[position + it]) && level.isIn(SUPPORTS_VEGETATION, level[position + it + Directions.DOWN]) }
            "tall_dry_grass" -> HORIZONTAL.any { isAir(level[position + it]) && level.isIn(SUPPORTS_DRY_VEGETATION, level[position + it + Directions.DOWN]) }
            "pumpkin_stem", "melon_stem" -> state.int("age") != 7
            "cave_vines", "cave_vines_plant" -> !state.bool("berries")
            "crimson_fungus", "warped_fungus" -> level[below].path() == path.replace("fungus", "nylium") && level.inside(above.y)
            "netherrack" -> (isAir(level[above]) || level[above]?.stateFlags?.sky == true) && cube(position).any { level.isIn(NYLIUM, level[it]) }
            "seagrass" -> isWater(level[above])
            "sea_pickle" -> state.bool("waterlogged") && level.isIn(CORAL_BLOCKS, level[below])
            "kelp" -> isWater(level[above]) && level.inside(above.y)
            "kelp_plant" -> head(level, position, "kelp_plant", "kelp", Directions.UP)
            "twisting_vines_plant" -> head(level, position, "twisting_vines_plant", "twisting_vines", Directions.UP)
            "weeping_vines_plant" -> head(level, position, "weeping_vines_plant", "weeping_vines", Directions.DOWN)
            "big_dripleaf" -> level.inside(above.y) && level[above].let { isAir(it) || isWater(it) || it.path() == "small_dripleaf" }
            "big_dripleaf_stem" -> head(level, position, "big_dripleaf_stem", "big_dripleaf", Directions.UP)
            "small_dripleaf" -> if (state.value("half") == "lower") level[above].let { it.path() == "small_dripleaf" && it!!.value("half") == "upper" } else level[below].let { it.path() == "small_dripleaf" && it!!.value("half") == "lower" }
            "pitcher_crop" -> pitcher(level, position, state)
            "bamboo" -> bamboo(level, position)
            "pale_hanging_moss" -> {
                var at = below
                while (level[at].path() == "pale_hanging_moss") at += Directions.DOWN
                airInside(at)
            }

            "pale_moss_carpet" -> carpet(level, position, state)
            "glow_lichen" -> lichen(level, position, state)
            else -> false
        }
    }

    private fun cube(position: BlockPosition) = (-1..1).flatMap { x -> (-1..1).flatMap { y -> (-1..1).map { z -> BlockPosition(position.x + x, position.y + y, position.z + z) } } }

    /** A body block: the first block past the body in [direction] must be [head] and satisfy its own condition. */
    private fun head(level: BlockPredicates.Level, position: BlockPosition, body: String, head: String, direction: Directions): Boolean {
        var at = position + direction
        while (level[at].path() == body) at += direction
        val state = level[at] ?: return false
        return state.path() == head && valid(level, at, state)
    }

    private fun pitcher(level: BlockPredicates.Level, position: BlockPosition, state: BlockState): Boolean {
        val lower = when {
            state.value("half") == "lower" -> position
            level[position + Directions.DOWN].let { it.path() == "pitcher_crop" && it!!.value("half") == "lower" } -> position + Directions.DOWN
            else -> return false
        }
        val age = level[lower]!!.int("age")
        if (age >= 4 || level.rawLight(lower) < PITCHER_LIGHT) return false
        val above = lower + Directions.UP
        if (!level.inside(above.y)) return false
        return age + 1 < 3 || level[above].let { isAir(it) || it.path() == "pitcher_crop" }
    }

    private fun bamboo(level: BlockPredicates.Level, position: BlockPosition): Boolean {
        fun count(direction: Directions): Int {
            var count = 0
            while (count < BAMBOO_LIMIT && level[BlockPosition(position.x, position.y + direction.vector.y * (count + 1), position.z)].path() == "bamboo") count++
            return count
        }

        val above = count(Directions.UP)
        val below = count(Directions.DOWN)
        if (above + below + 1 >= BAMBOO_LIMIT) return false
        val top = BlockPosition(position.x, position.y + above, position.z)
        if (level[top]!!.int("stage") == 1) return false
        val free = top + Directions.UP
        return level.inside(free.y) && isAir(level[free])
    }

    /** Attachable from [position] toward [direction]: the neighbour's support or empty-context collision face toward us is full. */
    fun attachable(level: BlockPredicates.Level, position: BlockPosition, direction: Directions): Boolean {
        val flags = level[position + direction]?.stateFlags ?: return false
        val face = direction.inverted
        return flags.isFaceSturdy(face) || FaceShape.of(flags.collision, face.name.lowercase()).isFull
    }

    private fun lichen(level: BlockPredicates.Level, position: BlockPosition, state: BlockState): Boolean {
        fun has(state: BlockState?, face: Directions) = state?.bool(face.name.lowercase()) == true
        fun passes(at: BlockPosition, face: Directions): Boolean {
            val target = level[at]
            val placeable = isAir(target) || target.path() == "glow_lichen" || (isWater(target) && target!!.value("level") == "0")
            return placeable && !(target.path() == "glow_lichen" && has(target, face)) && attachable(level, at, face)
        }
        for (face in Directions.VALUES) {
            if (!has(state, face)) continue
            for (direction in Directions.VALUES) {
                if (direction.axis == face.axis || has(state, direction)) continue
                if (passes(position, direction) || passes(position + direction, face) || passes(position + direction + face, direction.inverted)) return true
            }
        }
        return false
    }

    private fun carpet(level: BlockPredicates.Level, position: BlockPosition, state: BlockState): Boolean {
        if (!state.bool("bottom")) return false
        val above = position + Directions.UP
        val upper = level[above]
        val carpet = upper.path() == "pale_moss_carpet"
        if (carpet && upper!!.bool("bottom")) return false
        if (!carpet && upper != null && !upper.block.base.replaceable) return false
        val top = level[above + Directions.UP]
        val sides = SIDES.map { side ->
            val name = side.name.lowercase()
            when {
                !attachable(level, above, side) || state.value(name) == "none" -> "none"
                top.path() == "pale_moss_carpet" && !top!!.bool("bottom") && top.value(name) != "none" -> "tall"
                else -> "low"
            }
        }
        if (sides.all { it == "none" }) return false
        return !carpet || SIDES.withIndex().any { (index, side) -> upper!!.value(side.name.lowercase()) != sides[index] }
    }

    private val WATER = minecraft("water")
}
