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

package org.libreblock.data.entities.entities.projectile

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.damage.DamageSource
import org.libreblock.data.entities.entities.Cushion
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.ExperienceOrb
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.LeashFenceKnotEntity
import org.libreblock.data.entities.entities.decoration.Painting
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Tilts
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.physics.ShapeClip
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Shared projectile client simulation of entity/client-entities 39. */
object ProjectileMotion {
    val BUBBLE = minecraft("bubble")
    private val ARROW = minecraft("arrow")
    private const val DEGREES = (180.0 / PI)
    private const val MARGIN = 1.0E-7

    class BlockHit(val position: Vec3d, val block: BlockPosition? = null, val axis: Axes? = null, val border: Boolean = false)

    class EntityHit(val entity: Entity, val position: Vec3d)

    /** Entity hit margin (entity/mob-client-ticks 1). */
    fun hitMargin(age: Int) = ((age - 2) / 20.0f).coerceIn(0.0f, 0.3f)

    /** Target block power of a hit at [position] on a face of [axis] (entity/mob-client-ticks 3). */
    fun targetPower(position: Vec3d, axis: Axes): Int {
        val x = abs(position.x - floor(position.x) - 0.5)
        val y = abs(position.y - floor(position.y) - 0.5)
        val z = abs(position.z - floor(position.z) - 0.5)
        val distance = when (axis) {
            Axes.X -> max(y, z)
            Axes.Y -> max(x, z)
            Axes.Z -> max(x, y)
        }
        return max(1, ceil(15.0 * ((0.5 - distance) / 0.5).coerceIn(0.0, 1.0)).toInt())
    }

    /** Block projectile-hit hook (entity/mob-client-ticks 3). */
    fun Entity.blockHook(hit: BlockHit) {
        val position = hit.block ?: return
        val state = session.world[position] ?: return
        when (state.block.identifier) {
            MinecraftBlocks.BIG_DRIPLEAF -> {
                session.world[position] = state.withProperties(BlockProperties.DRIPSTONE_TILT to Tilts.FULL)
                session.world.random.nextFloat()
                session.world.soundSeeds.nextLong()
            }
            MinecraftBlocks.TARGET -> session.world[position] = state.withProperties(BlockProperties.REDSTONE_POWER to targetPower(hit.position, hit.axis ?: return))
        }
    }

    fun source(session: PlaySession, id: ResourceLocation, owner: Entity?, direct: Entity? = null): DamageSource {
        val type = session.registries.damageType[id] ?: DamageType(id, 0.0, null, null)
        return DamageSource(type, owner, direct)
    }

    /** Client hurtability of [target] (entity/mob-client-ticks 4). */
    fun hurts(target: Entity, owner: Entity?, source: DamageSource? = null): Boolean {
        val damage = source ?: this.source(target.session, ARROW, owner)
        val attacker = damage.causingEntity ?: owner
        fun bypasses() = !target.isInvulnerableTo(damage)
        return when (target) {
            is EndCrystal -> bypasses() && attacker !is EnderDragon
            is ItemFrame -> bypasses()
            is Painting, is LeashFenceKnotEntity -> bypasses()
            is Cushion -> bypasses() && when (attacker) {
                is LocalPlayerEntity -> attacker.abilities.mayBuild
                is PlayerEntity -> attacker.gamemode.canBuild
                else -> true
            }
            is ItemEntity -> bypasses() && target.canBeHurtBy(damage)
            is ExperienceOrb -> bypasses()
            is Boat, is AbstractMinecart, is ShulkerBullet -> true
            else -> false
        }
    }

    /** Point where the segment from [start] along [delta] enters the box (face clip; starts inside or on the box do not hit). */
    fun AABB.segment(start: Vec3d, delta: Vec3d): Vec3d? {
        if (delta.length2() < 1.0E-7) return null
        return ShapeClip.clip(this, start, start + delta, false)?.point
    }

    fun near(age: Int, distance2: Double) = age < 2 && distance2 < 12.25

    fun within(distance2: Double, size: Double) = distance2 < size * size

    val Entity.inWater: Boolean get() = physics.submersion[WaterFluid] > 0.0

    /** 4 bubbles at [position] − [velocity] × 0.25 with [velocity]. */
    fun Entity.bubbles(position: Vec3d, velocity: Vec3d) {
        repeat(4) { particle(BUBBLE, position - velocity * 0.25, velocity) }
    }

    private fun shift(base: Float, target: Float): Float {
        var value = base
        while (target - value < -180.0f) value -= 360.0f
        while (target - value >= 180.0f) value += 360.0f
        return value
    }

    private fun lerp(base: Float, target: Float, factor: Float): Float {
        val shifted = shift(base, target)
        return shifted + factor * (target - shifted)
    }

    /** Rule A: towards the motion from [base]. */
    fun ruleA(velocity: Vec3d, base: EntityRotation, yaw: Float = (atan2(velocity.x, velocity.z) * DEGREES).toFloat()): EntityRotation {
        val pitch = (atan2(velocity.y, sqrt(velocity.x * velocity.x + velocity.z * velocity.z)) * DEGREES).toFloat()
        return EntityRotation(lerp(base.yaw, yaw, 0.2f), lerp(base.pitch, pitch, 0.2f))
    }

    /** Rule B: towards the motion from the old rotation by [factor], only for a nonzero velocity. */
    fun ruleB(velocity: Vec3d, old: EntityRotation, factor: Float): EntityRotation? {
        if (velocity.x == 0.0 && velocity.y == 0.0 && velocity.z == 0.0) return null
        val horizontal = sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
        val yaw = (atan2(velocity.z, velocity.x) * DEGREES).toFloat() + 90.0f
        val pitch = (atan2(horizontal, velocity.y) * DEGREES).toFloat() - 90.0f
        return EntityRotation(lerp(old.yaw, yaw, factor), lerp(old.pitch, pitch, factor))
    }

    /** First block collision shape or world border hit by the segment from [start] along [delta] (entity/mob-client-ticks 1). */
    fun Entity.clip(delta: Vec3d, start: Vec3d = physics.position, border: Boolean = true): BlockHit? {
        val end = start + delta
        val area = AABB(min(start.x, end.x) - MARGIN, min(start.y, end.y) - MARGIN, min(start.z, end.z) - MARGIN, max(start.x, end.x) + MARGIN, max(start.y, end.y) + MARGIN, max(start.z, end.z) + MARGIN)
        var best = Double.POSITIVE_INFINITY
        var point: Vec3d? = null
        var block: BlockPosition? = null
        var axis: Axes? = null
        WorldIterator(area, session.world, physics.positionInfo.chunk).forEachCollision(EntityCollisionContext(this, aabb = area)) { position, shape ->
            val hit = ShapeClip.clip(shape + position, start, end) ?: return@forEachCollision
            val distance = Vec3dUtil.distance2(start, hit.point)
            if (distance >= best) return@forEachCollision
            best = distance
            point = hit.point
            block = position
            axis = hit.face.axis
        }
        val hit = point?.let { BlockHit(it, block, axis) }
        if (border) session.world.border.clip(start, hit?.position ?: end)?.let { return BlockHit(it.position, it.blockPosition, it.direction.axis, true) }
        return hit
    }
}
