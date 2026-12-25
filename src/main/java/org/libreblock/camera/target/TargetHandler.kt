/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.camera.target

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.camera.SessionCamera
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.camera.target.targets.GenericTarget
import org.libreblock.camera.target.targets.MissTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragonPart
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.entities.entities.projectile.ShulkerBullet
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.resolveOutlineShape
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.FluidStates.height
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.view.person.CameraPlacement
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.InteractionMath
import org.libreblock.physics.ShapeClip
import org.libreblock.physics.ShapeClip.Hit
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.tags.MinecraftTagTypes
import kotlin.math.floor
import kotlin.math.sign
import kotlin.math.sqrt

/** The tick hit result of combat/interaction (Hit result). A miss is `null`. */
class TargetHandler(
    private val camera: SessionCamera,
) {
    var target: GenericTarget? by observed(null)
        private set
    var result: GenericTarget? = null
        private set

    fun update() {
        val entity = camera.entity
        if ((entity.physics as EntityPhysics<*>?) == null) return
        val result = pick(eye = tickEye(entity))
        this.result = result
        target = result.takeUnless { it is MissTarget }
    }

    private fun tickEye(entity: Entity): Vec3d {
        val old = entity.physics.oldPosition
        val current = entity.physics.position
        return Vec3d(
            old.x + 1.0 * (current.x - old.x),
            old.y + 1.0 * (current.y - old.y) + entity.eyeHeight.toDouble(),
            old.z + 1.0 * (current.z - old.z),
        )
    }

    /** The frame raycast from the camera entity's interpolated [eye] and [rotation]; input keeps the tick hit. */
    fun update(eye: Vec3d, rotation: EntityRotation) {
        val entity = camera.entity
        if ((entity.physics as EntityPhysics<*>?) == null) return
        target = pick(entity, eye, rotation).takeUnless { it is MissTarget }
    }

    /** The frame raycast from the camera entity's drawn pose: its interpolated position with the current eye height; the local player turns per frame, so its current rotation. */
    fun draw() {
        val entity = camera.entity
        val rotation = when (entity) {
            is LocalPlayerEntity -> entity.physics.rotation
            is LivingEntity -> EntityRotation(CameraPlacement.headYaw(entity.renderInfo.partial, entity.oldHeadYaw, entity.physics.headYaw), entity.renderInfo.rotation.pitch)
            else -> entity.renderInfo.rotation
        }
        update(entity.renderInfo.position.plus(y = entity.eyeHeight.toDouble()), rotation)
    }

    private fun viewYaw(entity: Entity): Float = if (entity is LivingEntity && entity !is LocalPlayerEntity) entity.physics.headYaw else entity.physics.rotation.yaw

    private fun tickRotation(entity: Entity) = EntityRotation(viewYaw(entity), entity.physics.rotation.pitch)

    private val session get() = camera.session

    fun eye(entity: Entity): Vec3d {
        val position = entity.physics.position
        return Vec3d(position.x, position.y + entity.eyeHeight.toDouble(), position.z)
    }

    fun pick(entity: Entity = camera.entity, eye: Vec3d = eye(entity), rotation: EntityRotation = tickRotation(entity)): GenericTarget {
        val player = session.player
        val blockRange = player.attributes[MinecraftAttributes.BLOCK_INTERACTION_RANGE]
        val entityRange = player.attributes[MinecraftAttributes.ENTITY_INTERACTION_RANGE]
        attackRange(entity, eye(entity), blockRange, eye)?.let { return it.result }
        return defaultRay(entity, eye, InteractionMath.view(rotation.pitch, rotation.yaw), blockRange, entityRange)
    }

    fun defaultRay(entity: Entity, eye: Vec3d, view: Vec3d, blockRange: Double, entityRange: Double): GenericTarget {
        val range = maxOf(blockRange, entityRange)
        val end = eye + view * range
        val block = blockRay(eye, end)
        val blockDistance2 = distance2(eye, block.point)
        val length = if (block.target is BlockTarget) sqrt(blockDistance2) else range
        val limit = if (block.target is BlockTarget) blockDistance2 else range * range
        val aabb = entity.physics.aabb ?: AABB(eye, eye)
        val region = aabb.extend(view * length).grow(1.0)
        val hit = searchEntities(entity, eye, eye + view * length, region, limit)
        if (hit != null && distance2(eye, hit.position) < blockDistance2) {
            return filter(hit, eye, entityRange)
        }
        return filter(block.target, eye, blockRange)
    }

    private fun filter(target: GenericTarget, eye: Vec3d, range: Double): GenericTarget {
        val distance = distance2(eye, target.position)
        if (distance < range * range) return target
        return miss(target.position, sqrt(distance), InteractionMath.approximate(target.position - eye))
    }

    private fun miss(point: Vec3d, distance: Double, face: Directions) = MissTarget(point, distance, face, block(point))

    class Ray(val target: GenericTarget) {
        val point get() = target.position
    }

    enum class FluidModes { NONE, SOURCE_ONLY, ANY }

    /** Statement 21: the ray an item use casts, from the player's current eye, length B, with [mode]. */
    fun fluidRay(mode: FluidModes): GenericTarget {
        val player = session.player
        val eye = eye(player)
        val rotation = player.physics.rotation
        val end = eye + InteractionMath.view(rotation.pitch, rotation.yaw) * player.attributes[MinecraftAttributes.BLOCK_INTERACTION_RANGE]
        return traverse(eye, end, mode).target
    }

    /** Statement 14: traverses the cells from [start] to [end] and tests outline shapes (no fluids). */
    fun blockRay(start: Vec3d, end: Vec3d, border: Boolean = false): Ray {
        val ray = traverse(start, end, FluidModes.NONE)
        if (!border) return ray
        val world = session.world.border
        if (!world.isInside(start.x, start.z) || world.isInside(ray.point.x, ray.point.z)) return ray
        if (world.maxX() - BORDER_INSET < world.minX() || world.maxZ() - BORDER_INSET < world.minZ()) {
            session.world.failBorder(IllegalArgumentException("Can not clamp into the world border")) // block/client-prediction 8.8
            return ray
        }
        val point = Vec3d(ray.point.x.coerceIn(world.minX(), world.maxX() - BORDER_INSET), ray.point.y, ray.point.z.coerceIn(world.minZ(), world.maxZ() - BORDER_INSET))
        val position = block(point)
        val state = session.world[position] ?: session.registries.block[AIR]?.states?.default ?: return ray
        return Ray(BlockTarget(point, sqrt(distance2(start, point)), InteractionMath.approximate(ray.point - start), state, session.world.getBlockEntity(position), position, false, true))
    }

    /** The first block hit ignoring fluids, and the first block outline shape or non-empty fluid hit (ui/debug-overlay 4.7 and 4.8). */
    fun raycastBlock(origin: Vec3d, front: Vec3d, maxDistance: Double = 20.0): Pair<BlockTarget?, BlockTarget?> {
        val end = origin + front * maxDistance
        return Pair(traverse(origin, end, FluidModes.NONE).target as? BlockTarget, traverse(origin, end, FluidModes.ANY).target as? BlockTarget)
    }

    /** [raycastBlock] from the previous tick's pose of [entity]. */
    fun raycastBlock(entity: Entity): Pair<BlockTarget?, BlockTarget?> {
        val old = entity.physics.oldRotation
        val yaw = if (entity is LivingEntity && entity !is LocalPlayerEntity) entity.oldHeadYaw else old.yaw
        return raycastBlock(entity.physics.oldPosition.plus(y = entity.eyeHeight.toDouble()), InteractionMath.view(old.pitch, yaw))
    }

    /** The first block visual shape hit, ignoring fluids. */
    fun visualRay(origin: Vec3d, front: Vec3d, maxDistance: Double): BlockTarget? {
        val camera = OutlinedBlock.camera(session)
        val context = ShapeContext.of(camera)
        val collision = camera?.let { EntityCollisionContext.of(it) }
        return traverse(origin, origin + front * maxDistance, FluidModes.NONE) { state, position -> visual(state, position, context, collision) }.target as? BlockTarget
    }

    private fun traverse(start: Vec3d, end: Vec3d, mode: FluidModes, shape: (BlockState, BlockPosition) -> Shape? = ::outline): Ray {
        val miss = Ray(miss(end, sqrt(distance2(start, end)), InteractionMath.approximate(start - end)))
        if (start == end) return miss
        // the steps never pass the end when a coordinate is not finite
        if (!distance2(start, end).isFinite()) return miss
        val ex = end.x + -1.0E-7 * (start.x - end.x)
        val ey = end.y + -1.0E-7 * (start.y - end.y)
        val ez = end.z + -1.0E-7 * (start.z - end.z)
        val sx = start.x + -1.0E-7 * (end.x - start.x)
        val sy = start.y + -1.0E-7 * (end.y - start.y)
        val sz = start.z + -1.0E-7 * (end.z - start.z)
        var x = floor(sx).toInt()
        var y = floor(sy).toInt()
        var z = floor(sz).toInt()
        test(start, end, x, y, z, mode, shape)?.let { return Ray(it) }
        val dx = ex - sx
        val dy = ey - sy
        val dz = ez - sz
        val stepX = sign(dx).toInt()
        val stepY = sign(dy).toInt()
        val stepZ = sign(dz).toInt()
        val deltaX = if (stepX == 0) Double.MAX_VALUE else stepX / dx
        val deltaY = if (stepY == 0) Double.MAX_VALUE else stepY / dy
        val deltaZ = if (stepZ == 0) Double.MAX_VALUE else stepZ / dz
        var tx = deltaX * if (stepX > 0) 1.0 - frac(sx) else frac(sx)
        var ty = deltaY * if (stepY > 0) 1.0 - frac(sy) else frac(sy)
        var tz = deltaZ * if (stepZ > 0) 1.0 - frac(sz) else frac(sz)
        while (tx <= 1.0 || ty <= 1.0 || tz <= 1.0) {
            if (tx < ty) {
                if (tx < tz) {
                    x += stepX; tx += deltaX
                } else {
                    z += stepZ; tz += deltaZ
                }
            } else if (ty < tz) {
                y += stepY; ty += deltaY
            } else {
                z += stepZ; tz += deltaZ
            }
            test(start, end, x, y, z, mode, shape)?.let { return Ray(it) }
        }
        return miss
    }

    private fun test(start: Vec3d, end: Vec3d, x: Int, y: Int, z: Int, mode: FluidModes, shape: (BlockState, BlockPosition) -> Shape?): BlockTarget? {
        val dimension = session.world.dimension
        if (y < dimension.minY || y > dimension.maxY || x !in BlockPosition.MIN_X..BlockPosition.MAX_X || z !in BlockPosition.MIN_Z..BlockPosition.MAX_Z) return null
        val position = BlockPosition(x, y, z)
        val state = session.world[position] ?: return null
        var hit = shape(state, position)?.let { ShapeClip.clip(it, start, end) }
        val face = hit?.let { interaction(state, position, start, end, it) ?: it.face }
        if (hit != null && face != hit.face) hit = Hit(hit.point, face!!, hit.inside)
        val fluid = fluid(state, position, mode)?.let { ShapeClip.clip(it, start, end) }
        if (fluid != null && (hit == null || distance2(start, fluid.point) < distance2(start, hit.point))) hit = fluid
        hit ?: return null
        return BlockTarget(hit.point, sqrt(distance2(start, hit.point)), hit.face, state, session.world.getBlockEntity(position), position, hit.inside)
    }

    private val fluidHeights: MutableMap<FluidContent, Float> = HashMap()

    private fun fluid(state: BlockState, position: BlockPosition, mode: FluidModes): Shape? {
        if (mode == FluidModes.NONE) return null
        val content = state.fluidContent
        if (content.empty || (mode == FluidModes.SOURCE_ONLY && !content.source)) return null
        val height = synchronized(fluidHeights) {
            fluidHeights.getOrPut(content) { if (content.sameFluid(session.world[position + Directions.UP].fluidContent)) 1.0f else content.height }
        }
        return AABB(0.0, 0.0, 0.0, 1.0, height.toDouble(), 1.0) + position
    }

    private fun interaction(state: BlockState, position: BlockPosition, start: Vec3d, end: Vec3d, hit: Hit): Directions? {
        if (hit.inside) return null
        val shape = BlockShapes[state.block.identifier]?.interaction(state.shapeProperties(), position)?.plus(position) ?: return null
        val interaction = ShapeClip.clip(shape, start, end) ?: return null
        return if (distance2(start, interaction.point) < distance2(start, hit.point)) interaction.face else null
    }

    /** The outline (selection) shape of [state], moved to [position]. */
    fun outline(state: BlockState, position: BlockPosition): Shape? {
        val shape = state.resolveOutlineShape(session, position, session.world.getBlockEntity(position)) ?: return null
        return shape + position
    }

    /** The visual shape of [state], moved to [position]: a liquid's is its collision shape for the camera entity. */
    private fun visual(state: BlockState, position: BlockPosition, context: ShapeContext, collision: CollisionContext?): Shape? {
        (state.block as? FluidBlock)?.let { return it.getCollisionShape(session.world, collision, position, state)?.plus(position) }
        val shape = BlockShapes[state.block.identifier] ?: return outline(state, position)
        return shape.visual(state.shapeProperties(), position, context.with(session.world.getBlockEntity(position)))?.plus(position)
    }

    private fun searchEntities(camera: Entity, eye: Vec3d, end: Vec3d, region: AABB, limit: Double): EntityTarget? {
        var best = limit
        var result: Entity? = null
        var point: Vec3d? = null
        val root = camera.attachment.getRootVehicle() ?: camera
        for (entity in candidates(camera, region)) {
            val box = entity.physics.aabb!!.grow(pickRadius(entity))
            val entry = entry(box, eye, end)
            if (contains(box, eye)) {
                if (canPickFromInside(entity)) {
                    result = entity
                    point = entry ?: eye
                    best = 0.0
                }
            } else if (entry != null) {
                val distance = distance2(eye, entry)
                if (distance < best || best == 0.0) {
                    if ((entity.attachment.getRootVehicle() ?: entity) === root) {
                        if (best == 0.0) {
                            result = entity
                            point = entry
                        }
                    } else {
                        result = entity
                        point = entry
                        best = distance
                    }
                }
            }
        }
        if (result == null || point == null) return null
        return EntityTarget(point, sqrt(distance2(eye, point)), InteractionMath.approximate(point - eye), result)
    }

    /** Statement 17: the entities that can be picked in [region], ender dragon parts included. */
    fun candidates(camera: Entity, region: AABB): List<Entity> {
        val list = ArrayList<Entity>()
        val entities = session.world.entities
        for (entity in entities.intersecting(region, ::hittableType) + entities.dragonParts) {
            if (entity === camera || !canPick(entity)) continue
            val aabb = entity.physics.aabb ?: continue
            if (!aabb.intersects(region)) continue
            list += entity
        }
        return list
    }

    class AttackRangeResult(val result: GenericTarget)

    /** The stack whose attack range applies, or null while spectating. */
    fun activeStack(): ItemStack? {
        val player = session.player
        val using = player.using
        return when {
            player.gamemode == Gamemodes.SPECTATOR -> null
            using != null -> using.stack
            else -> player.items.inventory[EquipmentSlots.MAIN_HAND]
        }
    }

    /** `null` when the active item has no attack range or the default ray replaces the result. */
    fun attackRange(entity: Entity, eye: Vec3d, blockRange: Double, interpolated: Vec3d = eye): AttackRangeResult? {
        val range = InteractionComponents.map(activeStack(), InteractionComponents.ATTACK_RANGE) ?: return null
        val reach = reach(entity, range)
        val margin = (range["hitbox_margin"] as Float).toDouble()
        val view = InteractionMath.view(entity.physics.rotation.pitch, if (entity is LivingEntity) entity.physics.headYaw else entity.physics.rotation.yaw)
        val velocity = entity.knownMovement
        val near = eye + view * reach.first
        var far = eye + view * (reach.second + maxOf(0.0, velocity.x * view.x + velocity.y * view.y + velocity.z * view.z))
        val block = blockRay(eye, far, true)
        if (block.target is BlockTarget) {
            far = block.target.position
            if (distance2(eye, far) < distance2(eye, near)) return filtered(block.target, interpolated, blockRange)
        }
        var best: Entity? = null
        var point: Vec3d? = null
        var bestDistance = Double.MAX_VALUE
        val region = AABB(near - margin / 2.0, near + margin / 2.0).extend(far - near).grow(1.0)
        for (candidate in candidates(entity, region)) {
            val hit = rangeHit(candidate.physics.aabb!!, near, far, margin) ?: continue
            val distance = distance2(interpolated, hit)
            if (distance < bestDistance) {
                best = candidate
                point = hit
                bestDistance = distance
            }
        }
        if (best != null && point != null) {
            return AttackRangeResult(EntityTarget(point, sqrt(distance2(interpolated, point)), InteractionMath.approximate(point - interpolated), best))
        }
        return filtered(block.target, interpolated, blockRange)
    }

    private fun filtered(target: GenericTarget, eye: Vec3d, range: Double): AttackRangeResult? {
        return filter(target, eye, range).takeUnless { it is MissTarget }?.let { AttackRangeResult(it) }
    }

    fun reach(entity: Entity, range: Map<String, Any?>): Pair<Double, Double> {
        if (entity is PlayerEntity) {
            return if (entity.gamemode == Gamemodes.CREATIVE) Pair((range["min_creative_reach"] as Float).toDouble(), (range["max_creative_reach"] as Float).toDouble())
            else Pair((range["min_reach"] as Float).toDouble(), (range["max_reach"] as Float).toDouble())
        }
        val factor = range["mob_factor"] as Float
        return Pair((range["min_reach"] as Float * factor).toDouble(), (range["max_reach"] as Float * factor).toDouble())
    }

    private fun rangeHit(box: AABB, near: Vec3d, far: Vec3d, margin: Double): Vec3d? {
        if (contains(box, near)) return near
        entry(box, near, far)?.let { return it }
        if (margin <= 0.0) return null
        val outer = entry(box.grow(margin), near, far) ?: return null
        val center = box.center
        val stop = blockRay(outer, center, true).target.takeIf { it is BlockTarget }?.position ?: center
        return entry(box, outer, stop)
    }

    companion object {
        private val SOURCE_ONLY = setOf("bucket", "glass_bottle", "lily_pad", "frogspawn").map { minecraft(it) }.toSet()

        fun fluidMode(stack: ItemStack?): FluidModes {
            val identifier = stack?.item?.identifier ?: return FluidModes.NONE
            return when {
                identifier in SOURCE_ONLY || identifier.path.endsWith("_spawn_egg") -> FluidModes.SOURCE_ONLY
                identifier.path.endsWith("boat") || identifier.path.endsWith("raft") -> FluidModes.ANY
                else -> FluidModes.NONE
            }
        }

        private val AIR = minecraft("air")
        private val ENDER_DRAGON = minecraft("ender_dragon")
        private val REDIRECTABLE = minecraft("redirectable_projectile")
        private val DEFAULT_REDIRECTABLE = setOf(minecraft("fireball"), minecraft("wind_charge"), minecraft("breeze_wind_charge"))
        private val PICKABLE = setOf(
            "minecart", "chest_minecart", "command_block_minecart", "furnace_minecart", "hopper_minecart", "spawner_minecart", "tnt_minecart",
            "tnt", "falling_block", "end_crystal", "interaction", "shulker_bullet", "painting", "item_frame", "glow_item_frame", "leash_knot", "cushion",
        ).map { minecraft(it) }.toSet()
        const val BORDER_INSET = 0.000009999999747378752

        private fun frac(value: Double) = value - floor(value)

        /** The block position of a point (statement 5), clamped into the representable range. */
        fun block(point: Vec3d) = BlockPosition(
            floor(point.x).toInt().coerceIn(BlockPosition.MIN_X, BlockPosition.MAX_X),
            floor(point.y).toInt().coerceIn(BlockPosition.MIN_Y, BlockPosition.MAX_Y),
            floor(point.z).toInt().coerceIn(BlockPosition.MIN_Z, BlockPosition.MAX_Z),
        )

        fun distance2(a: Vec3d, b: Vec3d): Double {
            val x = a.x - b.x
            val y = a.y - b.y
            val z = a.z - b.z
            return x * x + y * y + z * z
        }

        fun contains(box: AABB, point: Vec3d): Boolean {
            return point.x >= box.min.x && point.x < box.max.x && point.y >= box.min.y && point.y < box.max.y && point.z >= box.min.z && point.z < box.max.z
        }

        fun redirectable(entity: Entity): Boolean {
            if (entity !is Projectile) return false
            val tags = entity.session.tags[MinecraftTagTypes.ENTITY_TYPE]
            if (tags?.get(REDIRECTABLE) == null) return entity.type.identifier in DEFAULT_REDIRECTABLE
            return tags.isIn(REDIRECTABLE, entity.type)
        }

        /** Whether a projectile's hit test may hit [entity]; unlike picking, a redirectable arrow stays hittable in the ground. */
        fun canBeHitByProjectile(entity: Entity): Boolean {
            if (entity is LocalPlayerEntity) return false
            if (entity is EnderDragonPart) return true
            if (entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR) return false
            if (entity is ArmorStand && entity.isMarker) return false
            return hittableType(entity)
        }

        /** Whether entities of this type can be hit at all. */
        fun hittableType(entity: Entity): Boolean {
            if (entity is EnderDragonPart) return true
            val identifier = entity.type.identifier
            if (entity is LivingEntity) return identifier != ENDER_DRAGON
            if (identifier in PICKABLE || identifier.path.endsWith("boat") || identifier.path.endsWith("raft")) return true
            return redirectable(entity)
        }

        fun canPick(entity: Entity) = canBeHitByProjectile(entity) && (entity !is AbstractArrow || !entity.inGround)

        fun pickRadius(entity: Entity) = if (entity is ShulkerBullet || redirectable(entity)) 1.0 else 0.0

        fun canPickFromInside(entity: Entity) = entity.type.identifier != minecraft("sulfur_cube") || (entity as? LivingEntity)?.equipment?.get(EquipmentSlots.BODY) == null

        /** Statement 15 for a single box: the entry point of the segment into [box], if any. */
        fun entry(box: AABB, start: Vec3d, end: Vec3d): Vec3d? {
            val hit = ShapeClip.clip(box, start, end, false) ?: return null
            return hit.point
        }
    }
}
