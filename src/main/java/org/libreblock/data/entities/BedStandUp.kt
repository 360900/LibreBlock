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


package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBIterator
import org.libreblock.data.world.World
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.VanillaMath.yawRad
import org.libreblock.physics.parts.climbing.ClimbingPhysics
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import org.libreblock.util.math.ApproxMath

/** Beds and the position an entity that leaves one stands up at. */
object BedStandUp {
    private const val STRAW_BED = "straw_bed"
    private const val FALLBACK_HEIGHT = 1.1
    private val INVALID_INSIDE = minecraft("invalid_spawn_inside")
    private val IMMUNE = minecraft("default_immune_to")
    private val FIRE = minecraft("fire")
    private val CAMPFIRES = minecraft("campfires")
    private val DANGEROUS = setOf("lava", "lava_cauldron", "magma_block", "wither_rose", "sweet_berry_bush", "cactus", "powder_snow")

    fun isBed(state: BlockState?) = with(BlockSurvival) { state.path().endsWith("_bed") }
    fun isStraw(state: BlockState?) = with(BlockSurvival) { state.path() == STRAW_BED }

    /** The position of a sleeper on the bed at [position], null when no bed counts there: a straw bed head needs its foot. */
    fun sleepPosition(world: World, position: BlockPosition): Vec3d? = with(BlockSurvival) {
        val state = world[position]
        if (!isBed(state)) return null
        val straw = isStraw(state)
        if (straw && state.value("part") == "head") {
            val foot = world[position + state!!.facing().inverted]
            if (!isStraw(foot) || foot.value("part") != "foot") return null
        }
        return Vec3d(position.x + 0.5, position.y + (if (straw) 0.25 else 0.5625) + 0.125, position.z + 0.5)
    }

    /** The bottom centre [entity] stands up at from the bed head at [bed], which points to [facing]. */
    fun find(entity: LivingEntity, bed: BlockPosition, facing: Directions): Vec3d {
        val right = with(BlockSurvival) { clockwise(facing) }
        val yaw = entity.physics.rotation.yaw.yawRad
        val away = right.vector.x * -VanillaMath.sin(yaw) + right.vector.z * VanillaMath.cos(yaw)
        val side = if (away > 0.0f) right.inverted else right
        val f = facing.inverted
        val s = side.inverted
        val around = arrayOf(
            bed + side, bed + side + f, bed + side + f + f, bed + f + f, bed + s + f + f, bed + s + f,
            bed + s, bed + s + facing, bed + facing, bed + side + facing,
        )
        val top = arrayOf(bed, bed + f)
        val lower by lazy { Array(around.size) { around[it] + Directions.DOWN } }
        val bunk = isBed(entity.session.world[bed + Directions.DOWN])

        for (safe in booleanArrayOf(true, false)) {
            around.firstNotNullOfOrNull { stand(entity, it, safe) }?.let { return it }
            if (bunk) lower.firstNotNullOfOrNull { stand(entity, it, safe) }?.let { return it }
            top.firstNotNullOfOrNull { stand(entity, it, safe) }?.let { return it }
        }
        return Vec3d(bed.x + 0.5, bed.y + FALLBACK_HEIGHT, bed.z + 0.5)
    }

    /** The yaw from [position] towards the bottom centre of [bed]. */
    fun yaw(position: Vec3d, bed: BlockPosition): Float {
        val x = bed.x + 0.5 - position.x
        val y = bed.y - position.y
        val z = bed.z + 0.5 - position.z
        val length = kotlin.math.sqrt(x * x + y * y + z * z)
        if (length == 0.0) return -90.0f
        return EntityAngles.wrap((ApproxMath.atan2(z / length, x / length) * 180.0 / VanillaMath.PI - 90.0).toFloat())
    }

    private fun stand(entity: LivingEntity, cell: BlockPosition, safe: Boolean): Vec3d? {
        val world = entity.session.world
        if (safe && isDangerous(entity, world[cell])) return null
        val floor = floor(world, cell) ?: return null
        if (floor >= 1.0) return null
        if (safe && floor <= 0.0 && isDangerous(entity, world[cell + Directions.DOWN])) return null
        val position = Vec3d(cell.x + 0.5, cell.y + floor, cell.z + 0.5)
        val width = entity.type.width / 2.0f
        val box = AABB(Vec3d(-width, 0.0f, -width), Vec3d(width, entity.type.height, width)) + position
        if (!world.isSpaceEmpty(aabb = box)) return null
        if (entity is PlayerEntity && (isInvalid(entity, cell) || isInvalid(entity, cell + Directions.UP))) return null
        return position.takeIf { world.border.isInside(box) }
    }

    private fun isInvalid(entity: LivingEntity, position: BlockPosition) = entity.session.world[position].isIn(entity.session.tags, INVALID_INSIDE)

    private fun floor(world: World, cell: BlockPosition): Double? {
        surface(world, cell)?.let { return it }
        return surface(world, cell + Directions.DOWN)?.takeIf { it >= 1.0 }?.let { it - 1.0 }
    }

    private fun surface(world: World, position: BlockPosition): Double? = with(BlockSurvival) {
        val state = world[position] ?: return null
        if (state.isIn(world.session.tags, ClimbingPhysics.TAG) || state.path().endsWith("_trapdoor") && state.value("open") == "true") return null
        return StateFlags.bounds(WorldIterator(AABBIterator(position, position), world).getCollisionShape(position, state, null))?.max?.y
    }

    private fun isDangerous(entity: LivingEntity, state: BlockState?): Boolean = with(BlockSurvival) {
        if (state == null) return false
        val tags = entity.session.tags
        if (state.isIn(tags, IMMUNE)) return false
        return state.path() in DANGEROUS || state.isIn(tags, FIRE) || state.value("lit") == "true" && state.isIn(tags, CAMPFIRES)
    }
}
