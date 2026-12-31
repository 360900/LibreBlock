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

import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.StateProperties
import org.libreblock.data.registries.blocks.shapes.bool
import org.libreblock.data.registries.blocks.shapes.int
import org.libreblock.data.registries.blocks.shapes.str
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager

/** Per-state light, occlusion, collision, redstone, suffocation and view flags, see spec `block/state-flags`. */
class StateFlags(
    val block: ResourceLocation,
    val properties: StateProperties,
    val rule: Rule,
    val occlusion: Shape?,
    val outline: Shape?,
    val collision: Shape?,
    val solid: Boolean,
    val damp: Int,
    val sky: Boolean,
    val conductor: Boolean,
    val suffocates: Boolean,
    val view: View,
    val full: Boolean,
    val fluid: FluidContent,
    val lightShape: Boolean,
    val skip: Skip,
    /** Whether this state's suffocation flag, and its view blocking when that is a plain yes, depend on the block being in the `minecraft:causes_suffocation` tag. */
    val tagged: Boolean = false,
) {
    val faces by lazy { Array(DIRECTIONS.size) { FaceShape.of(occlusion, DIRECTIONS[it]) } }
    val legacySolid by lazy { LegacySolid.of(block, collision) }
    private val sturdy by lazy { BlockShapes[block]?.support(properties).let { support -> BooleanArray(DIRECTIONS.size) { FaceShape.of(support, DIRECTIONS[it]).isFull } } }

    fun isFaceSturdy(direction: Directions) = sturdy[direction.ordinal]

    fun face(direction: String) = faces[DIRECTIONS.indexOf(direction)]
    fun face(direction: Int) = faces[direction]

    /** Whether [block] counts as suffocating: always for untagged states, otherwise only when [block] is in `minecraft:causes_suffocation` of [tags]; missing tags, a missing block or a tag never received mean it is not. */
    private fun causesSuffocation(tags: TagManager?, block: RegistryItem?) = !tagged || (tags != null && block != null && tags.isIn(MinecraftTagTypes.BLOCK, CAUSES_SUFFOCATION, block))

    fun suffocates(tags: TagManager?, block: RegistryItem) = suffocates && causesSuffocation(tags, block)

    fun blocksView(near: AABB, position: BlockPosition = BlockPosition.EMPTY, tags: TagManager? = null, block: RegistryItem? = null): Boolean = when (view) {
        View.NONE -> false
        View.YES -> causesSuffocation(tags, block)
        View.BOUNDS -> bounds(outline)?.let { it + position }?.strictlyIntersects(near) ?: false
        View.BOXES -> boxes(occlusion).any { (it + position).strictlyIntersects(near) }
    }

    private fun AABB.strictlyIntersects(other: AABB) = max.x > other.min.x && min.x < other.max.x && max.y > other.min.y && min.y < other.max.y && max.z > other.min.z && min.z < other.max.z

    enum class View { NONE, YES, BOUNDS, BOXES }
    enum class Skip { NONE, SAME, FLUID, LEAVES, ICE, ROOTS, BARS }

    enum class Rule(val id: String) {
        AIR("air"), CUBE("cube"), CUBE_NC("cube-nc"), DENSE("dense"), OPEN("open"), OPEN_WL("open-wl"),
        SUBMERGED("submerged"), DIM("dim"), DIM_SELF("dim-self"), LIQUID("liquid"), GLASS("glass"), GRATE("grate"),
        TINTED("tinted"), LEAVES("leaves"), CLEAR("clear"), SLIME("slime"), CLEAR_NC("clear-nc"), ICE("ice"),
        CHORUS_FLOWER("chorus-flower"), ROOTS("roots"), BARRIER("barrier"), SHULKER("shulker"), MOVING("moving"),
        OUTLINE("outline"), OUTLINE_WL("outline-wl"), OUTLINE_LIT("outline-lit"), OUTLINE_NEAR("outline-near"),
        LECTERN("lectern"), SENSOR("sensor"), SHRIEKER("shrieker"), SHELF("shelf"), FENCE("fence"), GATE("gate"),
        BARS("bars"), SOIL("soil"), STAIRS("stairs"), SNOW("snow"), SLAB("slab"), PISTON("piston"),
        ;

        companion object {
            private val VALUES = entries.associateBy { it.id }
            fun of(id: String) = VALUES[id] ?: throw IllegalArgumentException("Unknown flag rule: $id")
        }
    }

    companion object {
        private val DIRECTIONS = arrayOf("down", "up", "north", "south", "west", "east")
        private val BARS_TAG = minecraft("bars")
        private val ICE_TAG = minecraft("face_occluding_ice_blocks")
        private val MANGROVE_ROOTS = minecraft("mangrove_roots")
        private val CAUSES_SUFFOCATION = minecraft("causes_suffocation")
        private val TAGGED = setOf(Rule.CUBE, Rule.CUBE_NC, Rule.CLEAR, Rule.SLIME, Rule.CLEAR_NC, Rule.ICE, Rule.BARRIER)

        private fun boxes(shape: Shape?): List<AABB> = when (shape) {
            null -> emptyList()
            is AABB -> listOf(shape)
            is AABBList -> shape.aabbs.toList()
            else -> emptyList()
        }

        fun bounds(shape: Shape?): AABB? {
            if (shape is AABB) return shape
            val boxes = boxes(shape)
            if (boxes.isEmpty()) return null
            return AABB(
                boxes.minOf { it.min.x }, boxes.minOf { it.min.y }, boxes.minOf { it.min.z },
                boxes.maxOf { it.max.x }, boxes.maxOf { it.max.y }, boxes.maxOf { it.max.z },
            )
        }

        private fun fullCollision(shape: Shape?): Boolean = isFull(shape)

        fun isFull(shape: Shape?): Boolean {
            if (shape == AABB.BLOCK) return true
            val boxes = boxes(shape)
            if (boxes.isEmpty()) return false
            if (boxes.any { it.min.x < -1.0E-7 || it.min.y < -1.0E-7 || it.min.z < -1.0E-7 || it.max.x > 1.0 + 1.0E-7 || it.max.y > 1.0 + 1.0E-7 || it.max.z > 1.0 + 1.0E-7 }) return false
            val xs = (boxes.flatMap { listOf(it.min.x, it.max.x) } + 0.0 + 1.0).distinct().sorted()
            val ys = (boxes.flatMap { listOf(it.min.y, it.max.y) } + 0.0 + 1.0).distinct().sorted()
            val zs = (boxes.flatMap { listOf(it.min.z, it.max.z) } + 0.0 + 1.0).distinct().sorted()
            for (x in xs.zipWithNext()) for (y in ys.zipWithNext()) for (z in zs.zipWithNext()) {
                val cx = (x.first + x.second) / 2
                val cy = (y.first + y.second) / 2
                val cz = (z.first + z.second) / 2
                if (boxes.none { cx >= it.min.x && cx <= it.max.x && cy >= it.min.y && cy <= it.max.y && cz >= it.min.z && cz <= it.max.z }) return false
            }
            return true
        }

        fun canCull(state: StateFlags, neighbour: StateFlags, direction: Directions, cutoutLeaves: Boolean = true, tags: TagManager? = null): Boolean {
            val opposite = direction.inverted
            val neighbourFace = neighbour.face(opposite.ordinal)
            if (neighbourFace.isFull) return true
            if (state.skipMatches(neighbour, direction, cutoutLeaves, tags)) return true
            if (neighbourFace.empty) return false
            val stateFace = state.face(direction.ordinal)
            if (stateFace.empty) return false
            return neighbourFace.covers(stateFace)
        }

        private fun TagManager?.has(tag: ResourceLocation, block: ResourceLocation) = this?.tag(MinecraftTagTypes.BLOCK, tag)?.identifiers?.contains(block) == true

        private fun StateFlags.skipMatches(neighbour: StateFlags, direction: Directions, cutoutLeaves: Boolean, tags: TagManager?): Boolean {
            return when (skip) {
                Skip.NONE -> false
                Skip.SAME -> block == neighbour.block
                Skip.FLUID -> !fluid.empty && fluid.sameFluid(neighbour.fluid)
                Skip.LEAVES -> !cutoutLeaves && neighbour.rule == Rule.LEAVES
                Skip.ICE -> block == neighbour.block || tags.has(ICE_TAG, neighbour.block)
                Skip.ROOTS -> neighbour.block == MANGROVE_ROOTS && (direction == Directions.UP || direction == Directions.DOWN)
                Skip.BARS -> {
                    val back = direction.inverted.name.lowercase()
                    if (block == neighbour.block) {
                        direction == Directions.UP || direction == Directions.DOWN || (properties.bool(direction.name.lowercase()) && neighbour.properties.bool(back))
                    } else {
                        tags.has(BARS_TAG, block) && tags.has(BARS_TAG, neighbour.block) && direction != Directions.UP && direction != Directions.DOWN &&
                            properties.bool(direction.name.lowercase()) && neighbour.properties.bool(back)
                    }
                }
            }
        }

        private fun StateProperties.wet() = bool("waterlogged")

        fun of(
            block: ResourceLocation,
            properties: StateProperties,
            occlusion: Shape?,
            outline: Shape?,
            collision: Shape?,
            lightShape: Boolean,
            lid: Double = 0.0,
            closed: Boolean = lid <= 0.0,
        ): StateFlags {
            val rule = BlockFlags.rule(block)
            val wet = properties.wet()
            val data = when (rule) {
                Rule.AIR -> Data(sky = true)
                Rule.CUBE -> Data(cond = true, suff = true, view = View.YES)
                Rule.CUBE_NC -> Data(suff = true, view = View.YES)
                Rule.DENSE -> Data(cond = true, suff = true, view = View.YES)
                Rule.OPEN -> Data(sky = true)
                Rule.OPEN_WL -> if (wet) Data(fluid = FluidContent.WATER_SOURCE) else Data(sky = true)
                Rule.SUBMERGED -> Data(fluid = FluidContent.WATER_SOURCE)
                Rule.DIM -> Data()
                Rule.DIM_SELF -> Data(skip = Skip.SAME)
                Rule.LIQUID -> Data(skip = Skip.FLUID)
                Rule.GLASS -> Data(sky = true, skip = Skip.SAME)
                Rule.GRATE -> if (wet) Data(sky = true, fluid = FluidContent.WATER_SOURCE, skip = Skip.SAME) else Data(sky = true, skip = Skip.SAME)
                Rule.TINTED -> Data(sky = false, skip = Skip.SAME)
                Rule.LEAVES -> if (wet) Data(fluid = FluidContent.WATER_SOURCE, skip = Skip.LEAVES) else Data(skip = Skip.LEAVES)
                Rule.CLEAR -> Data(cond = true, suff = true, view = View.YES)
                Rule.SLIME -> Data(cond = true, suff = true, view = View.YES, skip = Skip.SAME)
                Rule.CLEAR_NC -> Data(suff = true, view = View.YES)
                Rule.ICE -> Data(suff = true, view = View.YES, skip = Skip.ICE)
                Rule.CHORUS_FLOWER -> Data()
                Rule.ROOTS -> if (wet) Data(cond = true, fluid = FluidContent.WATER_SOURCE, skip = Skip.ROOTS) else Data(cond = true, skip = Skip.ROOTS)
                Rule.BARRIER -> if (wet) Data(cond = true, suff = true, view = View.YES, fluid = FluidContent.WATER_SOURCE) else Data(sky = true, cond = true, suff = true, view = View.YES)
                Rule.SHULKER -> if (closed) Data(cond = lid == 0.0, suff = true, view = View.YES) else Data(cond = lid == 0.0)
                Rule.MOVING -> Data(sky = true)
                Rule.OUTLINE -> Data(sky = true)
                Rule.OUTLINE_WL -> if (wet) Data(fluid = FluidContent.WATER_SOURCE) else Data(sky = true)
                Rule.OUTLINE_LIT -> Data(sky = true)
                Rule.OUTLINE_NEAR -> Data(sky = true, view = View.BOUNDS)
                Rule.LECTERN -> Data(sky = true)
                Rule.SENSOR -> if (wet) Data(fluid = FluidContent.WATER_SOURCE) else Data(sky = true)
                Rule.SHRIEKER -> if (wet) Data(fluid = FluidContent.WATER_SOURCE) else Data()
                Rule.SHELF -> if (wet) Data(fluid = FluidContent.WATER_SOURCE) else Data(sky = true)
                Rule.FENCE -> if (wet) Data(fluid = FluidContent.WATER_SOURCE) else Data(sky = true)
                Rule.GATE -> Data(sky = true)
                Rule.BARS -> if (wet) Data(fluid = FluidContent.WATER_SOURCE, skip = Skip.BARS) else Data(sky = true, skip = Skip.BARS)
                Rule.SOIL -> Data(sky = true, suff = true, view = View.YES)
                Rule.STAIRS -> if (wet) Data(fluid = FluidContent.WATER_SOURCE, view = View.BOXES) else Data(sky = true, view = View.BOXES)
                Rule.SNOW -> snow(properties)
                Rule.SLAB -> slab(block, properties, wet)
                Rule.PISTON -> if (properties.bool("extended")) Data(sky = true) else Data(suff = true, view = View.YES)
            }

            val solid = isFull(occlusion)
            val density = when {
                solid -> 15
                data.sky -> 0
                else -> 1
            }
            val damp = when {
                rule == Rule.LEAVES -> 1
                rule == Rule.TINTED -> 15
                else -> density
            }
            val fluid = when (rule) {
                Rule.LIQUID -> FluidContent.resolve(block, properties)
                else -> data.fluid
            }
            val view = when {
                rule == Rule.SLAB && block.path == "petrified_oak_slab" -> if (properties.str("type") == "double") View.YES else View.NONE
                else -> data.view
            }

            return StateFlags(
                block = block,
                properties = properties,
                rule = rule,
                occlusion = occlusion,
                outline = outline,
                collision = collision,
                solid = solid,
                damp = damp,
                sky = data.sky,
                conductor = data.cond,
                suffocates = data.suff,
                view = view,
                full = fullCollision(collision),
                fluid = fluid,
                lightShape = lightShape,
                skip = data.skip,
                tagged = rule in TAGGED || rule == Rule.SLAB && properties.str("type") == "double",
            )
        }

        private fun snow(properties: StateProperties): Data {
            val layers = properties.int("layers", 1)
            return if (layers >= 8) Data(view = View.BOUNDS) else Data(sky = true, view = View.BOUNDS)
        }

        private fun slab(block: ResourceLocation, properties: StateProperties, wet: Boolean): Data {
            if (properties.str("type") == "double") {
                return if (wet) Data(cond = true, suff = true, view = View.BOUNDS, fluid = FluidContent.WATER_SOURCE) else Data(cond = true, suff = true, view = View.BOUNDS)
            }
            return if (wet) Data(view = View.BOUNDS, fluid = FluidContent.WATER_SOURCE) else Data(sky = true, view = View.BOUNDS)
        }

        private class Data(
            val sky: Boolean = false,
            val cond: Boolean = false,
            val suff: Boolean = false,
            val view: View = View.NONE,
            val fluid: FluidContent = FluidContent.EMPTY,
            val skip: Skip = Skip.NONE,
        )
    }
}
