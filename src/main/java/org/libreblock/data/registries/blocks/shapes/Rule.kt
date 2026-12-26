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

package org.libreblock.data.registries.blocks.shapes

import org.libreblock.data.registries.blocks.properties.MultipartDirections
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition

internal fun StateProperties.str(key: String): String? = when (val value = this[key]) {
    is String -> value.lowercase()
    is Enum<*> -> when (val name = value.name.lowercase()) {
        "upper" -> "top"
        "lower" -> "bottom"
        else -> name
    }
    else -> value?.toString()?.lowercase()
}

internal fun StateProperties.bool(key: String, default: Boolean = false): Boolean = when (val value = this[key]) {
    is Boolean -> value
    MultipartDirections.SIDE -> true
    MultipartDirections.NONE -> false
    null -> default
    else -> value.toString().toBooleanStrictOrNull() ?: default
}

// Stairs and trapdoors serialize the same half as "top" that pitcher crops call "upper".
private fun StateProperties.upperHalf() = when (str("half")) {
    "top", "upper" -> true
    else -> false
}

internal fun StateProperties.int(key: String, default: Int = 0): Int = when (val value = this[key]) {
    is Number -> value.toInt()
    else -> value?.toString()?.toIntOrNull() ?: default
}

internal fun axisOf(facing: String?) = when (facing) {
    "east", "west" -> "x"
    else -> "z"
}

internal fun opposite(direction: String?) = when (direction) {
    "up" -> "down"
    "down" -> "up"
    "north" -> "south"
    "south" -> "north"
    "east" -> "west"
    else -> "east"
}

internal enum class Rule(val id: String) {
    FULL("full"),
    EMPTY("empty"),
    LIQUID("liquid"),
    LIGHT("light"),
    MOVING_PISTON("moving_piston"),
    FULL_NO_COLLISION("full_no_collision"),
    LEAVES("leaves"),
    GLASS("glass"),
    HONEY("honey"),
    SINKING("sinking"),
    CHORUS_FLOWER("chorus_flower"),
    SHULKER("shulker"),
    SCAFFOLDING("scaffolding"),
    POWDER_SNOW("powder_snow"),
    SCULK_SHRIEKER("sculk_shrieker"),
    COMPOSTER("composter"),
    PISTON("piston"),
    PISTON_HEAD("piston_head"),
    SLAB("slab"),
    STAIRS("stairs"),
    WALL("wall"),
    FENCE("fence"),
    FENCE_GATE("fence_gate"),
    PANE("pane"),
    DOOR("door"),
    TRAPDOOR("trapdoor"),
    BUTTON("button"),
    PRESSURE_PLATE("pressure_plate"),
    CARPET("carpet"),
    PALE_MOSS_CARPET("pale_moss_carpet"),
    SNOW("snow"),
    BED("bed"),
    STRAW_BED("straw_bed"),
    RAIL("rail"),
    CHEST("chest"),
    WALL_THIN("wall_thin"),
    HANGING_SIGN("hanging_sign"),
    WALL_HANGING_SIGN("wall_hanging_sign"),
    LANTERN("lantern"),
    CHAIN("chain"),
    ROD("rod"),
    NETHER_PORTAL("nether_portal"),
    FLOWER_POT("flower_pot"),
    ANVIL("anvil"),
    CAULDRON("cauldron"),
    HOPPER("hopper"),
    GRINDSTONE("grindstone"),
    LEVER("lever"),
    LECTERN("lectern"),
    BELL("bell"),
    BIG_DRIPLEAF("big_dripleaf"),
    BIG_DRIPLEAF_STEM("big_dripleaf_stem"),
    CRYSTAL("crystal"),
    CANDLE("candle"),
    CAKE("cake"),
    CROP("crop"),
    SEA_PICKLE("sea_pickle"),
    TURTLE_EGG("turtle_egg"),
    END_PORTAL_FRAME("end_portal_frame"),
    FACE_PLATE("face_plate"),
    WIRE("wire"),
    TRIPWIRE("tripwire"),
    FLOWER("flower"),
    BAMBOO_SAPLING("bamboo_sapling"),
    BAMBOO("bamboo"),
    PROPAGULE("propagule"),
    DRIPSTONE("dripstone"),
    GROUND_COVER("ground_cover"),
    SHELF("shelf"),
    SHELF_MUSHROOM("shelf_mushroom"),
    CHORUS_PLANT("chorus_plant"),
    HANGING_MOSS("hanging_moss"),
    FIXED("fixed"),
    ;

    fun moved(block: ResourceLocation) = when (this) {
        FLOWER, BAMBOO_SAPLING, BAMBOO, PROPAGULE -> true
        DRIPSTONE -> block.path != "icicle"
        else -> false
    }

    /** Whether the collision depends on more than the state: its place, the asking entity or a block entity. */
    fun contextual(block: ResourceLocation) = when (this) {
        LIQUID, MOVING_PISTON, POWDER_SNOW, SCAFFOLDING, SHULKER -> true
        else -> moved(block)
    }

    fun outline(shape: BlockShape, p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> = when (this) {
        FULL, LEAVES, GLASS, HONEY, SINKING, CHORUS_FLOWER, POWDER_SNOW, SCULK_SHRIEKER, FULL_NO_COLLISION -> FULL_SHAPE
        EMPTY, LIQUID, MOVING_PISTON -> emptyList()
        LIGHT -> if (context.item == LIGHT_ITEM) FULL_SHAPE else emptyList()
        SHULKER -> shulkerOutline(p, context)
        SCAFFOLDING -> scaffoldingOutline(p, context)
        COMPOSTER -> composterOutline(p)
        PISTON -> if (p.bool("extended")) PISTON_EXTENDED.allDirections(p.str("facing")) else FULL_SHAPE
        PISTON_HEAD -> pistonHead(p)
        SLAB -> slab(p)
        STAIRS -> stairs(p)
        WALL -> wallOutline(p)
        FENCE -> fenceOutline(p)
        FENCE_GATE -> fenceGateOutline(p)
        PANE -> pane(p)
        DOOR -> NORTH_DOOR.horizontal(doorFacing(p))
        TRAPDOOR -> trapdoor(p)
        BUTTON -> button(p)
        PRESSURE_PLATE -> pressurePlate(p)
        CARPET -> listOf(box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0))
        PALE_MOSS_CARPET -> paleMossCarpet(p)
        SNOW -> snowOutline(p)
        BED -> bed(p)
        STRAW_BED -> strawBed(p)
        RAIL -> if (p.str("shape")?.startsWith("ascending_") == true) listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0)) else listOf(box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0))
        CHEST -> chest(p)
        WALL_THIN -> (shape.data("north") as List<Box>).horizontal(p.str("facing"))
        HANGING_SIGN -> hangingSign(p)
        WALL_HANGING_SIGN -> WALL_HANGING_OUTLINE.horizontalAxis(axisOf(p.str("facing")))
        LANTERN -> lantern(p)
        CHAIN -> CHAIN_SHAPE.allAxis(p.str("axis"))
        ROD -> ROD_SHAPE.allDirections(p.str("facing"))
        NETHER_PORTAL -> PORTAL_SHAPE.horizontalAxis(p.str("axis"))
        FLOWER_POT -> listOf(box(5.0, 0.0, 5.0, 11.0, 6.0, 11.0))
        ANVIL -> ANVIL_SHAPE.horizontalAxis(axisOf(p.str("facing")))
        CAULDRON -> cauldronOutline(p)
        HOPPER -> hopperOutline(p)
        GRINDSTONE -> grindstone(p)
        LEVER -> lever(p)
        LECTERN -> lecternOutline(p)
        BELL -> bell(p)
        BIG_DRIPLEAF -> bigDripleafOutline(p)
        BIG_DRIPLEAF_STEM -> BIG_DRIPLEAF_STEM_SHAPE.horizontal(p.str("facing"))
        CRYSTAL -> crystal(shape, p)
        CANDLE -> candle(p)
        CAKE -> listOf(box(1.0 + 2 * p.int("bites"), 0.0, 1.0, 15.0, 8.0, 15.0))
        CROP -> crop(shape, p)
        SEA_PICKLE -> seaPickle(p)
        TURTLE_EGG -> turtleEgg(p)
        END_PORTAL_FRAME -> endPortalFrame(p)
        FACE_PLATE -> facePlate(shape.block.path, p)
        WIRE -> wire(p)
        TRIPWIRE -> if (p.bool("attached")) listOf(box(0.0, 1.0, 0.0, 16.0, 2.5, 16.0)) else listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0))
        FLOWER -> listOf(box(5.0, 0.0, 5.0, 11.0, 10.0, 11.0))
        BAMBOO_SAPLING -> listOf(box(4.0, 0.0, 4.0, 12.0, 12.0, 12.0))
        BAMBOO -> if (p.str("leaves") == "large") listOf(box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0)) else listOf(box(5.0, 0.0, 5.0, 11.0, 16.0, 11.0))
        PROPAGULE -> propagule(p)
        DRIPSTONE -> dripstone(p)
        GROUND_COVER -> groundCover(shape.block.path, p)
        SHELF -> SHELF_SHAPE.horizontal(p.str("facing"))
        SHELF_MUSHROOM -> shelfMushroom(p).horizontal(p.str("facing"))
        CHORUS_PLANT -> chorusPlant(p)
        HANGING_MOSS -> listOf(if (p.bool("tip")) box(1.0, 2.0, 1.0, 15.0, 16.0, 15.0) else box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0))
        FIXED -> shape.boxes
    }

    fun collision(shape: BlockShape, p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> = when (this) {
        EMPTY, FULL_NO_COLLISION, LIGHT, BUTTON, PRESSURE_PLATE, RAIL, NETHER_PORTAL, LEVER, BIG_DRIPLEAF_STEM, FACE_PLATE, WIRE, TRIPWIRE, FLOWER, BAMBOO_SAPLING, PROPAGULE, GROUND_COVER -> emptyList()
        LIQUID -> liquidCollision(shape, p, position, context)
        MOVING_PISTON -> movingPistonCollision(context)
        POWDER_SNOW -> powderSnowCollision(position, context)
        SCAFFOLDING -> scaffoldingCollision(p, position, context)
        COMPOSTER -> composterCollision(p)
        WALL -> wallCollision(p)
        FENCE -> fenceCollision(p)
        FENCE_GATE -> if (p.bool("open")) emptyList() else NORTH_FENCE_GATE_COLLISION.horizontalAxis(axisOf(p.str("facing")))
        SNOW -> snowCollision(p)
        SINKING -> listOf(box(0.0, 0.0, 0.0, 16.0, 14.0, 16.0))
        HONEY -> listOf(box(1.0, 0.0, 1.0, 15.0, 15.0, 15.0))
        BAMBOO -> listOf(box(6.5, 0.0, 6.5, 9.5, 16.0, 9.5))
        HANGING_SIGN -> emptyList()
        HANGING_MOSS -> emptyList()
        WALL_HANGING_SIGN -> WALL_HANGING_OUTLINE.subList(0, 1).horizontalAxis(axisOf(p.str("facing")))
        LECTERN -> LECTERN_BASE
        SHULKER -> shulkerOutline(p, context)
        SCULK_SHRIEKER -> listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0))
        PALE_MOSS_CARPET -> if (p.bool("bottom")) listOf(box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)) else emptyList()
        BIG_DRIPLEAF -> bigDripleafLeaf(p)
        CROP -> cropCollision(shape, p)
        WALL_THIN -> if (shape.data("collide") == true) outline(shape, p, position, ShapeContext.EMPTY) else emptyList()
        FIXED -> when (val collision = shape.data("collision")) {
            null -> outline(shape, p, position, ShapeContext.EMPTY)
            "none" -> emptyList()
            else -> collision as List<Box>
        }
        else -> outline(shape, p, position, ShapeContext.EMPTY)
    }

    fun interaction(shape: BlockShape, p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> = when (this) {
        SCAFFOLDING, COMPOSTER -> FULL_SHAPE
        CAULDRON -> listOf(box(2.0, 4.0, 2.0, 14.0, 16.0, 14.0))
        HOPPER -> hopperInteraction(p)
        else -> emptyList()
    }

    fun visual(shape: BlockShape, p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> = when (this) {
        GLASS, POWDER_SNOW, PANE -> emptyList()
        FENCE -> fenceOutline(p)
        SINKING -> FULL_SHAPE
        SNOW -> snowOutline(p)
        else -> collision(shape, p, position, context)
    }

    fun support(shape: BlockShape, p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> = when (this) {
        LEAVES -> emptyList()
        HONEY, SINKING -> FULL_SHAPE
        CHORUS_FLOWER -> listOf(box(1.0, 0.0, 1.0, 15.0, 15.0, 15.0))
        SHULKER -> shulkerSupport(p, context)
        MOVING_PISTON -> movingPistonCollision(ShapeContext(movingPiston = context.movingPiston))
        SCAFFOLDING -> SCAFFOLDING_STABLE
        FENCE_GATE -> if (p.bool("open")) emptyList() else NORTH_FENCE_GATE_SUPPORT.horizontalAxis(axisOf(p.str("facing")))
        SNOW -> snowOutline(p)
        HANGING_SIGN, WALL_HANGING_SIGN -> outline(shape, p, position, ShapeContext.EMPTY)
        else -> collision(shape, p, position, ShapeContext.EMPTY)
    }

    fun entityInside(shape: BlockShape, p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> = when (this) {
        POWDER_SNOW -> powderSnowCollision(position, context).ifEmpty { FULL_SHAPE }
        CAULDRON -> cauldronInside(shape.block.path, p)
        TRIPWIRE -> outline(shape, p, position, context)
        FIXED -> when (val inside = shape.data("inside")) {
            null -> FULL_SHAPE
            else -> inside as List<Box>
        }
        else -> FULL_SHAPE
    }

    fun occlusion(shape: BlockShape, p: StateProperties, position: BlockPosition): List<Box> = when (this) {
        FENCE -> FENCE_OCCLUSION + p.fenceArms(FENCE_OCCLUSION_ARM)
        FENCE_GATE -> fenceGateOcclusion(p)
        SCULK_SHRIEKER -> listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0))
        LECTERN -> LECTERN_BASE
        else -> outline(shape, p, position, ShapeContext.EMPTY)
    }

    fun lightShape(shape: BlockShape, p: StateProperties): Boolean = when (this) {
        SCULK_SHRIEKER, PISTON_HEAD, STAIRS, SNOW, LECTERN, END_PORTAL_FRAME, SHELF -> true
        PISTON -> p.bool("extended")
        SLAB -> p.str("type") != "double"
        FIXED -> shape.data("light") == true
        else -> false
    }

    companion object {
        private val VALUES = values().associateBy { it.id }
        private val LIGHT_ITEM = minecraft("light")

        internal fun of(id: String) = VALUES[id] ?: throw IllegalArgumentException("Unknown shape rule: $id")
    }
}

private val PISTON_EXTENDED = listOf(box(0.0, 0.0, 4.0))
private val NORTH_DOOR = listOf(box(0.0, 0.0, 13.0))
private val WALL_HANGING_OUTLINE = listOf(box(0.0, 14.0, 6.0, 16.0, 16.0, 10.0), box(1.0, 0.0, 7.0, 15.0, 10.0, 9.0))
private val CHAIN_SHAPE = listOf(box(6.5, 6.5, 0.0, 9.5, 9.5, 16.0))
private val ROD_SHAPE = listOf(box(6.0, 6.0, 0.0, 10.0, 10.0, 16.0))
private val PORTAL_SHAPE = listOf(box(6.0, 0.0, 0.0, 10.0, 16.0, 16.0))
private val ANVIL_SHAPE = listOf(box(2.0, 0.0, 2.0, 14.0, 4.0, 14.0), box(4.0, 4.0, 3.0, 12.0, 5.0, 13.0), box(6.0, 5.0, 4.0, 10.0, 10.0, 12.0), box(3.0, 10.0, 0.0, 13.0, 16.0, 16.0))
private val LECTERN_BASE = listOf(box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0), box(4.0, 2.0, 4.0, 12.0, 14.0, 12.0))
private val FENCE_OCCLUSION = listOf(box(6.0, 0.0, 6.0, 10.0, 16.0, 10.0))
private val FENCE_OCCLUSION_ARM = listOf(box(7.0, 6.0, 0.0, 9.0, 15.0, 8.0))
private val NORTH_FENCE_GATE_COLLISION = listOf(box(0.0, 0.0, 6.0, 16.0, 24.0, 10.0))
private val NORTH_FENCE_GATE_SUPPORT = listOf(box(0.0, 5.0, 6.0, 16.0, 24.0, 10.0))
private val SHELF_SHAPE = listOf(box(0.0, 12.0, 11.0, 16.0, 16.0, 13.0), box(0.0, 0.0, 13.0, 16.0, 16.0, 16.0), box(0.0, 0.0, 11.0, 16.0, 4.0, 13.0))
private val BIG_DRIPLEAF_STEM_SHAPE = listOf(box(5.0, 0.0, 9.0, 11.0, 16.0, 15.0))
private val SCAFFOLDING_STABLE = listOf(box(0.0, 14.0, 0.0, 16.0, 16.0, 16.0), box(0.0, 0.0, 0.0, 2.0, 16.0, 2.0), box(14.0, 0.0, 0.0, 16.0, 16.0, 2.0), box(14.0, 0.0, 14.0, 16.0, 16.0, 16.0), box(0.0, 0.0, 14.0, 2.0, 16.0, 16.0))
private val SCAFFOLDING_BOTTOM = listOf(box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0))
private val SCAFFOLDING_UNSTABLE = SCAFFOLDING_STABLE + SCAFFOLDING_BOTTOM
private val HOPPER_RIM = listOf(box(0.0, 10.0, 0.0, 16.0, 11.0, 16.0), box(0.0, 11.0, 0.0, 2.0, 16.0, 16.0), box(14.0, 11.0, 0.0, 16.0, 16.0, 16.0), box(2.0, 11.0, 0.0, 14.0, 16.0, 2.0), box(2.0, 11.0, 14.0, 14.0, 16.0, 16.0))
private val HOPPER_BODY = listOf(box(4.0, 4.0, 4.0, 12.0, 10.0, 12.0))
private val HOPPER_SPOUTS = mapOf(
    "down" to listOf(box(6.0, 0.0, 6.0, 10.0, 6.0, 10.0)),
    "north" to listOf(box(6.0, 4.0, 0.0, 10.0, 8.0, 8.0)),
    "east" to listOf(box(8.0, 4.0, 6.0, 16.0, 8.0, 10.0)),
    "south" to listOf(box(6.0, 4.0, 8.0, 10.0, 8.0, 16.0)),
    "west" to listOf(box(0.0, 4.0, 6.0, 8.0, 8.0, 10.0)),
)
private val GRINDSTONE_NORTH = listOf(box(4.0, 2.0, 0.0, 12.0, 14.0, 12.0), box(2.0, 6.0, 7.0, 4.0, 10.0, 16.0), box(2.0, 5.0, 3.0, 4.0, 11.0, 9.0), box(12.0, 6.0, 7.0, 14.0, 10.0, 16.0), box(12.0, 5.0, 3.0, 14.0, 11.0, 9.0))
private val GRINDSTONE_FLOOR = listOf(box(4.0, 4.0, 2.0, 12.0, 16.0, 14.0), box(2.0, 0.0, 6.0, 4.0, 9.0, 10.0), box(2.0, 7.0, 5.0, 4.0, 13.0, 11.0), box(12.0, 0.0, 6.0, 14.0, 9.0, 10.0), box(12.0, 7.0, 5.0, 14.0, 13.0, 11.0))
private val GRINDSTONE_CEILING = listOf(box(4.0, 0.0, 2.0, 12.0, 12.0, 14.0), box(2.0, 7.0, 6.0, 4.0, 16.0, 10.0), box(2.0, 3.0, 5.0, 4.0, 9.0, 11.0), box(12.0, 7.0, 6.0, 14.0, 16.0, 10.0), box(12.0, 3.0, 5.0, 14.0, 9.0, 11.0))
private val LEVER_NORTH = listOf(box(5.0, 4.0, 10.0, 11.0, 12.0, 16.0))
private val BELL_BODY = listOf(box(5.0, 6.0, 5.0, 11.0, 13.0, 11.0), box(4.0, 4.0, 4.0, 12.0, 6.0, 12.0))
private val CAULDRON_OUTLINE = listOf(
    box(0.0, 3.0, 0.0, 16.0, 4.0, 16.0),
    box(0.0, 4.0, 0.0, 2.0, 16.0, 16.0), box(14.0, 4.0, 0.0, 16.0, 16.0, 16.0),
    box(2.0, 4.0, 0.0, 14.0, 16.0, 2.0), box(2.0, 4.0, 14.0, 14.0, 16.0, 16.0),
    box(0.0, 0.0, 0.0, 4.0, 3.0, 2.0), box(0.0, 0.0, 0.0, 2.0, 3.0, 4.0),
    box(12.0, 0.0, 0.0, 16.0, 3.0, 2.0), box(14.0, 0.0, 0.0, 16.0, 3.0, 4.0),
    box(0.0, 0.0, 14.0, 4.0, 3.0, 16.0), box(0.0, 0.0, 12.0, 2.0, 3.0, 16.0),
    box(12.0, 0.0, 14.0, 16.0, 3.0, 16.0), box(14.0, 0.0, 12.0, 16.0, 3.0, 16.0),
)

private fun StateProperties.fenceArms(arm: List<Box>) = HORIZONTAL.filter { bool(it) }.flatMap { arm.horizontal(it) }

private fun shulkerOutline(p: StateProperties, context: ShapeContext): List<Box> {
    val extension = 8.0 * context.lid.coerceIn(0.0, 1.0)
    return listOf(
        when (p.str("facing")) {
            "down" -> box(0.0, -extension, 0.0, 16.0, 16.0, 16.0)
            "north" -> box(0.0, 0.0, -extension, 16.0, 16.0, 16.0)
            "south" -> box(0.0, 0.0, 0.0, 16.0, 16.0, 16.0 + extension)
            "east" -> box(0.0, 0.0, 0.0, 16.0 + extension, 16.0, 16.0)
            "west" -> box(-extension, 0.0, 0.0, 16.0, 16.0, 16.0)
            else -> box(0.0, 0.0, 0.0, 16.0, 16.0 + extension, 16.0)
        },
    )
}

private fun shulkerSupport(p: StateProperties, context: ShapeContext): List<Box> = if (context.closed) {
    FULL_SHAPE
} else when (p.str("facing")) {
    "down" -> listOf(box(0.0, 15.0, 0.0, 16.0, 16.0, 16.0))
    "north" -> listOf(box(0.0, 0.0, 15.0, 16.0, 16.0, 16.0))
    "south" -> listOf(box(0.0, 0.0, 0.0, 16.0, 16.0, 1.0))
    "east" -> listOf(box(0.0, 0.0, 0.0, 1.0, 16.0, 16.0))
    "west" -> listOf(box(15.0, 0.0, 0.0, 16.0, 16.0, 16.0))
    else -> listOf(box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0))
}

private fun scaffoldingOutline(p: StateProperties, context: ShapeContext) = when {
    context.item == minecraft("scaffolding") -> FULL_SHAPE
    p.bool("bottom") -> SCAFFOLDING_UNSTABLE
    else -> SCAFFOLDING_STABLE
}

private fun scaffoldingCollision(p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> {
    if (context.placement) return emptyList()
    if (context.above(FULL_SHAPE, position, true) && !context.sneaking) return SCAFFOLDING_STABLE
    val aboveBase = if (context.empty) true else context.entityBottom > position.y - ShapeContext.ABOVE_TOLERANCE
    return if (p.int("distance") != 0 && p.bool("bottom") && aboveBase) SCAFFOLDING_BOTTOM else emptyList()
}

private fun liquidCollision(shape: BlockShape, p: StateProperties, position: BlockPosition, context: ShapeContext): List<Box> {
    if (context.fluidsSolid) return FULL_SHAPE
    if (p.int("level") != 0) return emptyList()
    val fluid = shape.block
    if (context.fluidWalker && shape.block.path == "lava") {
        val standing = listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0))
        if (context.above(standing, position, false) && context.fluidAbove != fluid) return standing
    }
    return emptyList()
}

private fun movingPistonCollision(context: ShapeContext): List<Box> {
    val piston = context.movingPiston ?: return emptyList()
    val base = if (!piston.extending && piston.source) {
        val moved = BlockShapes[piston.moved] ?: return emptyList()
        if (moved.rule == Rule.PISTON) listOf(box(0.0, 0.0, 4.0, 16.0, 16.0, 16.0)).allDirections(piston.direction) else emptyList()
    } else emptyList()

    if (context.movingDirection == (if (piston.extending) piston.direction else opposite(piston.direction)) && piston.progress < 1.0) return base

    val moved = if (piston.source) {
        val short = piston.extending != (1.0 - piston.progress < 0.25)
        val head = BlockShapes[minecraft("piston_head")] ?: return base
        head.collisionBoxes(mapOf("facing" to piston.direction, "short" to short))
    } else {
        BlockShapes[piston.moved]?.collisionBoxes(piston.movedProperties) ?: emptyList()
    }
    val distance = (if (piston.extending) piston.progress - 1.0 else 1.0 - piston.progress) * 16.0
    val movedBoxes = moved.map {
        when (piston.direction) {
            "up" -> box(it.x1, it.y1 + distance, it.z1, it.x2, it.y2 + distance, it.z2)
            "down" -> box(it.x1, it.y1 - distance, it.z1, it.x2, it.y2 - distance, it.z2)
            "east" -> box(it.x1 + distance, it.y1, it.z1, it.x2 + distance, it.y2, it.z2)
            "west" -> box(it.x1 - distance, it.y1, it.z1, it.x2 - distance, it.y2, it.z2)
            "south" -> box(it.x1, it.y1, it.z1 + distance, it.x2, it.y2, it.z2 + distance)
            else -> box(it.x1, it.y1, it.z1 - distance, it.x2, it.y2, it.z2 - distance)
        }
    }
    return base + movedBoxes
}

private fun powderSnowCollision(position: BlockPosition, context: ShapeContext): List<Box> {
    if (!context.entityContext || context.placement) return emptyList()
    if (context.fallDistance > 2.5f) return listOf(box(0.0, 0.0, 0.0, 16.0, 14.3999996185302734375, 16.0))
    if (context.fallingBlock) return FULL_SHAPE
    if (context.walkOnPowderSnow && context.above(FULL_SHAPE, position, false) && !context.sneaking) return FULL_SHAPE
    return emptyList()
}

private fun composterOutline(p: StateProperties): List<Box> {
    val level = p.int("level")
    val floor = if (level >= 8) 15.0 else (1 + 2 * level).coerceAtLeast(2).toDouble()
    return listOf(
        box(0.0, 0.0, 0.0, 16.0, floor, 16.0),
        box(0.0, floor, 0.0, 2.0, 16.0, 16.0), box(14.0, floor, 0.0, 16.0, 16.0, 16.0),
        box(2.0, floor, 0.0, 14.0, 16.0, 2.0), box(2.0, floor, 14.0, 14.0, 16.0, 16.0),
    )
}

private fun composterCollision(p: StateProperties) = composterOutline(emptyMap<String, Any>() + ("level" to 0))

private fun pistonHead(p: StateProperties): List<Box> {
    val north = listOf(box(0.0, 0.0, 0.0, 16.0, 16.0, 4.0), if (p.bool("short")) box(6.0, 6.0, 4.0, 10.0, 10.0, 16.0) else box(6.0, 6.0, 4.0, 10.0, 10.0, 20.0))
    return north.allDirections(p.str("facing"))
}

private fun slab(p: StateProperties): List<Box> = when (p.str("type")) {
    "top" -> listOf(box(0.0, 8.0, 0.0, 16.0, 16.0, 16.0))
    "double" -> FULL_SHAPE
    else -> listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0))
}

private fun stairs(p: StateProperties): List<Box> {
    val shape = p.str("shape") ?: "straight"
    val form = when (shape) {
        "outer_left", "outer_right" -> listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0), box(0.0, 8.0, 0.0, 8.0, 16.0, 8.0))
        "inner_left", "inner_right" -> listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0), box(0.0, 8.0, 0.0, 16.0, 16.0, 8.0), box(8.0, 8.0, 8.0, 16.0, 16.0, 16.0))
        else -> listOf(box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0), box(0.0, 8.0, 0.0, 16.0, 16.0, 8.0))
    }
    val facing = p.str("facing")
    val flipped = if (p.upperHalf()) form.map { box(it.x1, 16.0 - it.y2, it.z1, it.x2, 16.0 - it.y1, it.z2) } else form
    val key = when (shape) {
        "inner_left" -> counterClockwise(facing)
        "outer_right" -> clockwise(facing)
        else -> facing
    }
    return flipped.horizontal(key)
}

private fun wallOutline(p: StateProperties): List<Box> {
    val post = if (p.bool("up")) listOf(box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0)) else emptyList()
    return post + wallSides(p) { it }
}

private fun wallCollision(p: StateProperties): List<Box> {
    val post = if (p.bool("up")) listOf(box(4.0, 0.0, 4.0, 12.0, 24.0, 12.0)) else emptyList()
    return post + wallSides(p) { box(it.x1, 0.0, it.z1, it.x2, 24.0, it.z2) }
}

private inline fun wallSides(p: StateProperties, height: (Box) -> Box): List<Box> = HORIZONTAL.flatMap { side ->
    when (p.str(side)) {
        "low" -> listOf(height(box(5.0, 0.0, 0.0, 11.0, 14.0, 11.0))).horizontal(side)
        "tall" -> listOf(height(box(5.0, 0.0, 0.0, 11.0, 16.0, 11.0))).horizontal(side)
        else -> emptyList()
    }
}

private fun fenceOutline(p: StateProperties) = listOf(box(6.0, 0.0, 6.0, 10.0, 16.0, 10.0)) + p.fenceArms(listOf(box(6.0, 0.0, 0.0, 10.0, 16.0, 8.0)))
private fun fenceCollision(p: StateProperties) = listOf(box(6.0, 0.0, 6.0, 10.0, 24.0, 10.0)) + p.fenceArms(listOf(box(6.0, 0.0, 0.0, 10.0, 24.0, 8.0)))

private fun fenceGateOutline(p: StateProperties): List<Box> {
    val north = if (p.bool("in_wall")) listOf(box(0.0, 0.0, 6.0, 16.0, 13.0, 10.0)) else listOf(box(0.0, 0.0, 6.0, 16.0, 16.0, 10.0))
    return north.horizontalAxis(axisOf(p.str("facing")))
}

private fun fenceGateOcclusion(p: StateProperties): List<Box> {
    val lower = if (p.bool("in_wall")) 2.0 else 5.0
    val north = listOf(box(0.0, lower, 7.0, 2.0, lower + 11.0, 9.0), box(14.0, lower, 7.0, 16.0, lower + 11.0, 9.0))
    return north.horizontalAxis(axisOf(p.str("facing")))
}

private fun pane(p: StateProperties) = listOf(box(7.0, 0.0, 7.0, 9.0, 16.0, 9.0)) + p.fenceArms(listOf(box(7.0, 0.0, 0.0, 9.0, 16.0, 8.0)))

private fun doorFacing(p: StateProperties): String {
    val facing = p.str("facing")
    if (!p.bool("open")) return facing.horizontal()
    return if (p.str("hinge") == "right") counterClockwise(facing) else clockwise(facing)
}

private fun trapdoor(p: StateProperties): List<Box> {
    if (p.bool("open")) return NORTH_DOOR.horizontal(p.str("facing"))
    return if (p.upperHalf()) listOf(box(0.0, 13.0, 0.0, 16.0, 16.0, 16.0)) else listOf(box(0.0, 0.0, 0.0, 16.0, 3.0, 16.0))
}

private fun button(p: StateProperties): List<Box> {
    val north = if (p.bool("powered")) listOf(box(5.0, 6.0, 15.0, 11.0, 10.0, 16.0)) else listOf(box(5.0, 6.0, 14.0, 11.0, 10.0, 16.0))
    return north.attach(p.str("face"), p.str("facing"))
}

private fun pressurePlate(p: StateProperties): List<Box> {
    val pressed = p.bool("powered") || p.int("power") > 0
    return listOf(if (pressed) box(1.0, 0.0, 1.0, 15.0, 0.5, 15.0) else box(1.0, 0.0, 1.0, 15.0, 1.0, 15.0))
}

private fun paleMossCarpet(p: StateProperties): List<Box> {
    val carpet = if (p.bool("bottom")) listOf(box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)) else emptyList()
    val sides = HORIZONTAL.flatMap { side ->
        when (p.str(side)) {
            "low" -> listOf(box(0.0, 0.0, 0.0, 16.0, 10.0, 1.0)).horizontal(side)
            "tall" -> listOf(box(0.0, 0.0, 0.0, 16.0, 16.0, 1.0)).horizontal(side)
            else -> emptyList()
        }
    }
    val result = carpet + sides
    return result.ifEmpty { FULL_SHAPE }
}

private fun snowOutline(p: StateProperties) = listOf(box(0.0, 0.0, 0.0, 16.0, 2.0 * p.int("layers"), 16.0))
private fun snowCollision(p: StateProperties): List<Box> {
    val layers = p.int("layers")
    return if (layers <= 1) emptyList() else listOf(box(0.0, 0.0, 0.0, 16.0, 2.0 * (layers - 1), 16.0))
}

private fun bed(p: StateProperties): List<Box> {
    val north = listOf(box(0.0, 3.0, 0.0, 16.0, 9.0, 16.0), box(0.0, 0.0, 0.0, 3.0, 3.0, 3.0), box(13.0, 0.0, 0.0, 16.0, 3.0, 3.0))
    val facing = p.str("facing")
    return north.horizontal(if (p.str("part") == "foot") opposite(facing) else facing)
}

private fun strawBed(p: StateProperties): List<Box> {
    val facing = p.str("facing")
    return if (p.str("part") == "head") {
        (listOf(box(0.0, 0.0, 0.0, 16.0, 4.0, 16.0), box(0.0, 0.0, 0.0, 16.0, 5.0, 8.0))).horizontal(facing)
    } else {
        listOf(box(0.0, 0.0, 0.0, 16.0, 4.0, 16.0))
    }
}

private fun chest(p: StateProperties): List<Box> {
    if (p.str("type") == "single" || p.str("type") == null) return listOf(box(1.0, 0.0, 1.0, 15.0, 14.0, 15.0))
    val north = listOf(box(1.0, 0.0, 0.0, 15.0, 14.0, 15.0))
    val facing = p.str("facing")
    return north.horizontal(if (p.str("type") == "left") clockwise(facing) else counterClockwise(facing))
}

private fun hangingSign(p: StateProperties): List<Box> = when (p.int("rotation")) {
    0, 8 -> listOf(box(1.0, 0.0, 7.0, 15.0, 10.0, 9.0))
    4, 12 -> listOf(box(7.0, 0.0, 1.0, 9.0, 10.0, 15.0))
    else -> listOf(box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0))
}

private fun lantern(p: StateProperties): List<Box> = if (p.bool("hanging")) {
    listOf(box(5.0, 1.0, 5.0, 11.0, 8.0, 11.0), box(6.0, 8.0, 6.0, 10.0, 10.0, 10.0))
} else {
    listOf(box(5.0, 0.0, 5.0, 11.0, 7.0, 11.0), box(6.0, 7.0, 6.0, 10.0, 9.0, 10.0))
}

private fun cauldronOutline(p: StateProperties) = CAULDRON_OUTLINE

private fun cauldronInside(path: String, p: StateProperties): List<Box> = when (path) {
    "cauldron" -> FULL_SHAPE
    "lava_cauldron" -> CAULDRON_OUTLINE + listOf(box(2.0, 4.0, 2.0, 14.0, 15.0, 14.0))
    else -> CAULDRON_OUTLINE + listOf(box(2.0, 4.0, 2.0, 14.0, 6.0 + 3.0 * p.int("level"), 14.0))
}

private fun hopperOutline(p: StateProperties): List<Box> = HOPPER_RIM + HOPPER_BODY + (HOPPER_SPOUTS[p.str("facing")] ?: emptyList())
private fun hopperInteraction(p: StateProperties): List<Box> {
    val base = listOf(box(2.0, 11.0, 2.0, 14.0, 16.0, 14.0))
    val facing = p.str("facing")
    return if (facing != null && facing in HORIZONTAL) base + listOf(box(6.0, 8.0, 0.0, 10.0, 10.0, 4.0)).horizontal(facing) else base
}

private fun grindstone(p: StateProperties): List<Box> = when (p.str("face")) {
    "floor" -> GRINDSTONE_FLOOR.horizontal(p.str("facing"))
    "ceiling" -> GRINDSTONE_CEILING.horizontal(p.str("facing"))
    else -> GRINDSTONE_NORTH.horizontal(p.str("facing"))
}

private fun lever(p: StateProperties): List<Box> = when (p.str("face")) {
    "floor" -> listOf(box(5.0, 0.0, 4.0, 11.0, 6.0, 12.0)).horizontal(p.str("facing"))
    "ceiling" -> listOf(box(5.0, 10.0, 4.0, 11.0, 16.0, 12.0)).horizontal(p.str("facing"))
    else -> LEVER_NORTH.horizontal(p.str("facing"))
}

private fun lecternOutline(p: StateProperties): List<Box> {
    val north = LECTERN_BASE + listOf(box(0.0, 10.0, 1.0, 16.0, 14.0, 5.333333), box(0.0, 12.0, 5.333333, 16.0, 16.0, 9.666667), box(0.0, 14.0, 9.666667, 16.0, 18.0, 14.0))
    return north.horizontal(p.str("facing"))
}

private fun bell(p: StateProperties): List<Box> = when (p.str("attachment")) {
    "floor" -> listOf(box(0.0, 0.0, 4.0, 16.0, 16.0, 12.0)).horizontalAxis(axisOf(p.str("facing")))
    "ceiling" -> BELL_BODY + listOf(box(7.0, 13.0, 7.0, 9.0, 16.0, 9.0))
    "double_wall" -> (BELL_BODY + listOf(box(7.0, 13.0, 0.0, 9.0, 15.0, 16.0))).horizontalAxis(axisOf(p.str("facing")))
    else -> (BELL_BODY + listOf(box(7.0, 13.0, 0.0, 9.0, 15.0, 13.0))).horizontal(p.str("facing"))
}

private fun bigDripleafLeaf(p: StateProperties): List<Box> = when (p.str("tilt")) {
    "partial" -> listOf(box(0.0, 11.0, 0.0, 16.0, 13.0, 16.0))
    "full" -> emptyList()
    else -> listOf(box(0.0, 11.0, 0.0, 16.0, 15.0, 16.0))
}

private fun bigDripleafOutline(p: StateProperties) = bigDripleafLeaf(p) + listOf(box(5.0, 0.0, 9.0, 11.0, 13.0, 15.0)).horizontal(p.str("facing"))

private fun crystal(shape: BlockShape, p: StateProperties): List<Box> {
    val width = (shape.data("width") as Number).toDouble()
    val height = (shape.data("height") as Number).toDouble()
    val north = listOf(box(8.0 - width / 2.0, 8.0 - width / 2.0, 16.0 - height, 8.0 + width / 2.0, 8.0 + width / 2.0, 16.0))
    return north.allDirections(p.str("facing"))
}

private fun candle(p: StateProperties): List<Box> = when (p.int("candles")) {
    1 -> listOf(box(7.0, 0.0, 7.0, 9.0, 6.0, 9.0))
    2 -> listOf(box(5.0, 0.0, 6.0, 11.0, 6.0, 9.0))
    3 -> listOf(box(5.0, 0.0, 6.0, 10.0, 6.0, 11.0))
    else -> listOf(box(5.0, 0.0, 5.0, 11.0, 6.0, 10.0))
}

private fun crop(shape: BlockShape, p: StateProperties): List<Box> {
    val age = p.int("age")
    return when (shape.block.path) {
        "pitcher_crop" -> if (p.upperHalf()) pitcherUpper(age) else pitcherLower(age)
        "attached_pumpkin_stem", "attached_melon_stem" -> listOf(box(6.0, 0.0, 0.0, 10.0, 10.0, 10.0)).horizontal(p.str("facing"))
        "cocoa" -> listOf(box(6.0 - age, 7.0 - 2 * age, 1.0, 10.0 + age, 12.0, 5.0 + 2 * age)).horizontal(p.str("facing"))
        "wheat", "beetroots" -> listOf(box(0.0, 0.0, 0.0, 16.0, 2.0 + 2 * age, 16.0))
        "carrots", "potatoes" -> listOf(box(0.0, 0.0, 0.0, 16.0, 2.0 + age, 16.0))
        "torchflower_crop" -> listOf(box(5.0, 0.0, 5.0, 11.0, 6.0 + 4 * age, 11.0))
        "nether_wart" -> listOf(box(0.0, 0.0, 0.0, 16.0, 5.0 + 3 * age, 16.0))
        "pumpkin_stem", "melon_stem" -> listOf(box(7.0, 0.0, 7.0, 9.0, 2.0 + 2 * age, 9.0))
        "sweet_berry_bush" -> when (age) {
            0 -> listOf(box(3.0, 0.0, 3.0, 13.0, 8.0, 13.0))
            1, 2 -> listOf(box(1.0, 0.0, 1.0, 15.0, 16.0, 15.0))
            else -> FULL_SHAPE
        }
        else -> FULL_SHAPE
    }
}

private fun cropCollision(shape: BlockShape, p: StateProperties): List<Box> {
    if (shape.block.path == "cocoa") return crop(shape, p)
    if (shape.block.path != "pitcher_crop" || p.upperHalf()) return emptyList()
    return if (p.int("age") == 0) listOf(box(5.0, -1.0, 5.0, 11.0, 3.0, 11.0)) else listOf(box(3.0, -1.0, 3.0, 13.0, 5.0, 13.0))
}

private fun pitcherHeight(age: Int) = PITCHER_HEIGHTS[age.coerceIn(0, PITCHER_HEIGHTS.size - 1)]

private fun pitcherWidth(age: Int) = if (age == 0) 6.0 else 10.0

private fun pitcherLower(age: Int): List<Box> {
    val width = pitcherWidth(age)
    val top = minOf(16.0, pitcherHeight(age) - 1.0)
    return listOf(box(8.0 - width / 2.0, -1.0, 8.0 - width / 2.0, 8.0 + width / 2.0, top, 8.0 + width / 2.0))
}

private fun pitcherUpper(age: Int): List<Box> {
    val width = pitcherWidth(age)
    val top = maxOf(0.0, pitcherHeight(age) - 17.0)
    if (top <= 0.0) return emptyList()
    return listOf(box(8.0 - width / 2.0, 0.0, 8.0 - width / 2.0, 8.0 + width / 2.0, top, 8.0 + width / 2.0))
}

private fun seaPickle(p: StateProperties): List<Box> = when (p.int("pickles")) {
    1 -> listOf(box(6.0, 0.0, 6.0, 10.0, 6.0, 10.0))
    2 -> listOf(box(3.0, 0.0, 3.0, 13.0, 6.0, 13.0))
    3 -> listOf(box(2.0, 0.0, 2.0, 14.0, 6.0, 14.0))
    else -> listOf(box(2.0, 0.0, 2.0, 14.0, 7.0, 14.0))
}

private fun turtleEgg(p: StateProperties): List<Box> = if (p.int("eggs") == 1) listOf(box(3.0, 0.0, 3.0, 12.0, 7.0, 12.0)) else listOf(box(1.0, 0.0, 1.0, 15.0, 7.0, 15.0))

private fun endPortalFrame(p: StateProperties): List<Box> = if (p.bool("eye")) listOf(box(0.0, 0.0, 0.0, 16.0, 13.0, 16.0), box(4.0, 13.0, 4.0, 12.0, 16.0, 12.0)) else listOf(box(0.0, 0.0, 0.0, 16.0, 13.0, 16.0))

private fun facePlate(path: String, p: StateProperties): List<Box> {
    val directions = if (path == "glow_lichen" || path == "resin_clump" || path == "sculk_vein") DIRECTIONS else SIDES
    val plates = directions.filter { p.bool(it) }.map { PLATES.getValue(it) }
    if (plates.isNotEmpty()) return plates
    return if (path == "fire") listOf(box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0)) else FULL_SHAPE
}

private fun wire(p: StateProperties): List<Box> {
    val base = listOf(box(3.0, 0.0, 3.0, 13.0, 1.0, 13.0))
    return base + HORIZONTAL.flatMap { side ->
        when (p.str(side)) {
            "side" -> WIRE_SIDE.horizontal(side)
            "up" -> (WIRE_SIDE + WIRE_UP).horizontal(side)
            else -> emptyList()
        }
    }
}

private fun propagule(p: StateProperties): List<Box> {
    if (!p.bool("hanging")) return listOf(box(7.0, 0.0, 7.0, 9.0, 16.0, 9.0))
    val age = p.int("age")
    val min = PROPAGULE_HEIGHTS[age.coerceIn(0, PROPAGULE_HEIGHTS.size - 1)]
    return listOf(box(7.0, min, 7.0, 9.0, 16.0, 9.0))
}

private fun dripstone(p: StateProperties): List<Box> {
    val thickness = p.str("thickness") ?: "tip"
    return when (thickness) {
        "tip_merge" -> listOf(box(5.0, 0.0, 5.0, 11.0, 16.0, 11.0))
        "tip" -> if (p.str("vertical_direction") == "up") listOf(box(5.0, 0.0, 5.0, 11.0, 11.0, 11.0)) else listOf(box(5.0, 5.0, 5.0, 11.0, 16.0, 11.0))
        "frustum" -> listOf(box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0))
        "middle" -> listOf(box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0))
        else -> listOf(box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0))
    }
}

private fun groundCover(path: String, p: StateProperties): List<Box> {
    val height = if (path == "leaf_litter") 1.0 else 3.0
    val count = if (path == "leaf_litter") p.int("segment_amount", 1) else p.int("flower_amount", 1)
    val start = HORIZONTAL.indexOf(p.str("facing").horizontal())
    val quadrants = (0 until count.coerceIn(1, 4)).map { QUADRANTS[(start - it + 4) % 4] }
    val minX = quadrants.minOf { it[0] }
    val minZ = quadrants.minOf { it[1] }
    val maxX = quadrants.maxOf { it[2] }
    val maxZ = quadrants.maxOf { it[3] }
    return listOf(box(minX, 0.0, minZ, maxX, height, maxZ))
}

private fun shelfMushroom(p: StateProperties): List<Box> = if (p.int("age") == 0) {
    listOf(box(3.0, 9.0, 9.0, 13.0, 11.0, 16.0), box(5.0, 8.0, 12.0, 11.0, 9.0, 16.0))
} else {
    listOf(box(1.0, 8.0, 6.0, 15.0, 11.0, 16.0), box(4.0, 6.0, 10.0, 12.0, 8.0, 16.0))
}

private fun chorusPlant(p: StateProperties): List<Box> {
    val base = listOf(box(3.0, 3.0, 3.0, 13.0, 13.0, 13.0))
    return base + listOf(
        "north" to box(3.0, 3.0, 0.0, 13.0, 13.0, 8.0),
        "south" to box(3.0, 3.0, 8.0, 13.0, 13.0, 16.0),
        "east" to box(8.0, 3.0, 3.0, 16.0, 13.0, 13.0),
        "west" to box(0.0, 3.0, 3.0, 8.0, 13.0, 13.0),
        "up" to box(3.0, 8.0, 3.0, 13.0, 16.0, 13.0),
        "down" to box(3.0, 0.0, 3.0, 13.0, 8.0, 13.0),
    ).filter { p.bool(it.first) }.map { it.second }
}

private val PITCHER_HEIGHTS = listOf(4.0, 15.0, 17.0, 28.0, 32.0)
private val PROPAGULE_HEIGHTS = listOf(13.0, 10.0, 7.0, 3.0, 0.0)
private val DIRECTIONS = listOf("north", "east", "south", "west", "up", "down")
private val SIDES = listOf("north", "east", "south", "west", "up")
private val PLATES = mapOf(
    "north" to box(0.0, 0.0, 0.0, 16.0, 16.0, 1.0),
    "south" to box(0.0, 0.0, 15.0, 16.0, 16.0, 16.0),
    "east" to box(15.0, 0.0, 0.0, 16.0, 16.0, 16.0),
    "west" to box(0.0, 0.0, 0.0, 1.0, 16.0, 16.0),
    "up" to box(0.0, 15.0, 0.0, 16.0, 16.0, 16.0),
    "down" to box(0.0, 0.0, 0.0, 16.0, 1.0, 16.0),
)
private val WIRE_SIDE = listOf(box(3.0, 0.0, 0.0, 13.0, 1.0, 8.0))
private val WIRE_UP = listOf(box(3.0, 0.0, 0.0, 13.0, 16.0, 1.0))
private val QUADRANTS = listOf(listOf(0.0, 0.0, 8.0, 8.0), listOf(8.0, 0.0, 16.0, 8.0), listOf(8.0, 8.0, 16.0, 16.0), listOf(0.0, 8.0, 8.0, 16.0))
