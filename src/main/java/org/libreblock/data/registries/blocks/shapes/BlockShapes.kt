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

import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.blocks.base.BlockBases
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.PlacementCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.util.KUtil.toResourceLocation

/** Context of a shape query, see spec `block/shapes` section "Contexts". */
data class ShapeContext(
    /** The entity's y, compared against shape tops. */
    val entityBottom: Double = EMPTY_BOTTOM,
    val sneaking: Boolean = false,
    val item: ResourceLocation? = null,
    val placement: Boolean = false,
    val fluidsSolid: Boolean = false,
    /** Height-only contexts always use [entityBottom] for "above" tests. */
    val heightOnly: Boolean = false,
    val fallDistance: Float = 0.0f,
    val fallingBlock: Boolean = false,
    val walkOnPowderSnow: Boolean = false,
    val entityContext: Boolean = false,
    val fluidWalker: Boolean = false,
    val fluidAbove: ResourceLocation? = null,
    /** Shulker box lid progress, 0 closed to 1 open. */
    val lid: Double = 0.0,
    val closed: Boolean = lid <= 0.0,
    val movingPiston: MovingPiston? = null,
    /** Movement direction of a moving entity for the duration of one move. */
    val movingDirection: String? = null,
    val minecartBelow: BlockPosition? = null,
    val minecartNeighbour: BlockPosition? = null,
) {
    val empty get() = !placement && !fluidsSolid && !heightOnly && item == null && !sneaking && entityBottom == EMPTY_BOTTOM

    fun with(entity: BlockEntity?, movingDirection: String? = null): ShapeContext = when (entity) {
        is ShulkerBoxBlockEntity -> entity.animation.let { copy(lid = it.progress.toDouble(), closed = it.closed) }
        is PistonBlockEntity -> entity.motion.let { motion -> motion.movedState?.let { copy(movingPiston = MovingPiston(it.block.identifier, it.shapeProperties(), motion.facing.name.lowercase(), motion.extending, motion.source, motion.progress.toDouble()), movingDirection = movingDirection) } } ?: this
        else -> this
    }

    internal fun above(shape: List<Box>, position: BlockPosition, default: Boolean): Boolean {
        if (empty) return default
        if (shape.isEmpty()) return default
        return entityBottom > position.y + shape.maxOf { it.y2 } * Box.SIXTEENTH - ABOVE_TOLERANCE
    }

    companion object {
        const val EMPTY_BOTTOM = -1.7976931348623157E308
        const val ABOVE_TOLERANCE = 9.999999747378752E-6

        val EMPTY = ShapeContext()

        fun of(context: CollisionContext): ShapeContext = when (context) {
            is EntityCollisionContext -> ShapeContext(entityBottom = context.entityBottom, sneaking = context.descending, entityContext = true, minecartBelow = context.minecartBelow, minecartNeighbour = context.minecartNeighbour)
            is PlacementCollisionContext -> ShapeContext(entityBottom = context.entityBottom, sneaking = context.sneaking, item = context.item, placement = true)
            else -> ShapeContext(entityBottom = context.entityBottom)
        }

        /** The entity context of [entity], or the empty context without one. */
        fun of(entity: Entity?): ShapeContext {
            if (entity == null) return EMPTY
            val item = (entity as? LivingEntity)?.equipment?.get(EquipmentSlots.MAIN_HAND)?.item?.identifier
            val context = EntityCollisionContext.of(entity) ?: return ShapeContext(entityBottom = entity.physics.position.y, sneaking = entity.isSneaking, item = item, entityContext = true)
            return of(context).copy(item = item)
        }
    }
}

/** Data of a moving piston block entity, see spec `block/shapes` R5. */
data class MovingPiston(
    val moved: ResourceLocation,
    val movedProperties: Map<String, Any>,
    val direction: String,
    val extending: Boolean,
    val source: Boolean,
    val progress: Double,
)

/** The collision [shape] of a state for every place and entity. */
class FixedCollision(val shape: Shape?) {
    companion object {
        /** The collision depends on more than the state, or no rule gives it. */
        val NONE = FixedCollision(null)

        fun of(state: BlockState): FixedCollision {
            val rule = BlockShapes[state.block.identifier] ?: return NONE
            if (rule.rule.contextual(rule.block)) return NONE
            return FixedCollision(rule.collision(state.shapeProperties()))
        }
    }
}

/** A block's shape rule, see spec `block/shapes` section "Rules". */
class BlockShape internal constructor(
    val block: ResourceLocation,
    internal val rule: Rule,
    private val data: Map<String, Any> = emptyMap(),
) {
    internal val boxes get() = data["outline"] as? List<Box> ?: FULL_SHAPE

    fun outline(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY, context: ShapeContext = ShapeContext.EMPTY, offset: Boolean = true): Shape? =
        rule.outline(this, properties, position, context).maybeOffset(position, offset)

    fun collision(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY, context: ShapeContext = ShapeContext.EMPTY, offset: Boolean = true): Shape? {
        if (position == context.minecartBelow || position == context.minecartNeighbour) return null
        return rule.collision(this, properties, position, context).maybeOffset(position, offset)
    }

    fun interaction(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY, context: ShapeContext = ShapeContext.EMPTY): Shape? =
        rule.interaction(this, properties, position, context).shape()

    fun visual(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY, context: ShapeContext = ShapeContext.EMPTY): Shape? =
        rule.visual(this, properties, position, context).maybeOffset(position, true)

    fun support(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY, context: ShapeContext = ShapeContext.EMPTY, offset: Boolean = false): Shape? =
        rule.support(this, properties, position, context).maybeOffset(position, offset)

    fun entityInside(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY, context: ShapeContext = ShapeContext.EMPTY): Shape? =
        rule.entityInside(this, properties, position, context).shape()

    fun occlusion(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY): Shape? {
        if (BlockBases[block]?.occludes == false) return null
        return rule.occlusion(this, properties, position).shape()
    }

    fun lightShape(properties: StateProperties): Boolean = rule.lightShape(this, properties)

    internal fun data(key: String) = data[key]

    internal fun collisionBoxes(properties: StateProperties, position: BlockPosition = BlockPosition.EMPTY, context: ShapeContext = ShapeContext.EMPTY): List<Box> =
        rule.collision(this, properties, position, context)

    private fun List<Box>.maybeOffset(position: BlockPosition, offset: Boolean): Shape? {
        val shape = if (offset && rule.moved(block)) {
            val randomOffset = BlockBases[block]?.offset?.get(position.x, position.z)
            if (randomOffset == null) this else offsetLocal(randomOffset)
        } else this
        return shape.shape()
    }

    private fun List<Box>.offsetLocal(offset: de.bixilon.kmath.vec.vec3.d.Vec3d) = map {
        Box(it.x1 + offset.x * 16, it.y1 + offset.y * 16, it.z1 + offset.z * 16, it.x2 + offset.x * 16, it.y2 + offset.y * 16, it.z2 + offset.z * 16)
    }

    companion object {
        internal fun build(identifier: ResourceLocation, raw: Any): BlockShape {
            if (raw is String) return BlockShape(identifier, Rule.of(raw))

            val data = raw as Map<String, Any>
            return BlockShape(identifier, Rule.of(data["rule"].toString()), data.fixBoxes())
        }

        private fun Map<String, Any>.fixBoxes(): Map<String, Any> = mapValues { (key, value) ->
            when {
                key !in BOX_KEYS -> value
                value is List<*> -> value.map { row -> (row as List<*>).let { Box((it[0] as Number).toDouble(), (it[1] as Number).toDouble(), (it[2] as Number).toDouble(), (it[3] as Number).toDouble(), (it[4] as Number).toDouble(), (it[5] as Number).toDouble()) } }
                else -> value
            }
        }

        private val BOX_KEYS = setOf("outline", "collision", "inside", "north")
    }
}

typealias StateProperties = Map<String, Any>

fun BlockState.shapeProperties(): StateProperties = if (properties.isEmpty()) emptyMap() else properties.mapKeys { it.key.name }

object BlockShapes {
    private val FILE = libreblock("blocks/shapes.json")

    val shapes: Map<ResourceLocation, BlockShape> by lazy {
        IntegratedAssets.DEFAULT[FILE].readJson<Map<String, Any>>().entries.associate { (id, data) ->
            val identifier = id.toResourceLocation()
            identifier to BlockShape.build(identifier, data)
        }
    }

    operator fun get(block: ResourceLocation) = shapes[block]
}
