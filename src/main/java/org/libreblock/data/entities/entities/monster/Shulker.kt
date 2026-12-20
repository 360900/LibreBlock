/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.AbstractGolem
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class Shulker(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractGolem(session, entityType, data, position, rotation) {
    override val maxHeadTurn: Float get() = 180.0f

    override fun useBodyControl() = false

    override fun onSpawn(headYaw: Float) {
        super.onSpawn(headYaw)
        bodyYaw = 0.0f
        oldBodyYaw = 0.0f
    }

    override fun createInterpolator(): EntityInterpolator? = null

    override fun setVelocity(velocity: Vec3d) = Unit

    override fun isCollidableWith(other: Entity?) = !removed && health > 0.0

    @get:SynchronizedEntityData
    val attachmentFace: Directions
        get() = data.get(ATTACH_FACE_DATA, Directions.DOWN)

    @get:SynchronizedEntityData
    val attachmentPosition: BlockPosition?
        get() = data.get(ATTACH_POSITION_DATA, null)

    @get:SynchronizedEntityData
    val peek: Byte
        get() = data.get(PEEK_DATA, 0x00.toByte())

    @get:SynchronizedEntityData
    val color: RGBColor?
        get() = dyeColor?.rgb

    /** The dye colour from the colour byte: -128 to -1 are white, 16 to 127 are none (protocol/entity-metadata). */
    @get:SynchronizedEntityData
    val dyeColor: DyeColors?
        get() {
            val id = data.get(COLOR_DATA, 16)
            if (id < 0) return DyeColors.WHITE
            return DyeColors.VALUES.getOrNull(id)
        }

    var peekAmount = 0.0f
        private set
    var oldPeekAmount = 0.0f
        private set
    var oldAttachBlock: BlockPosition? = null
        private set
    var teleportInterp = 0
        private set

    init {
        data.observe<Any>(ATTACH_FACE_DATA) { if (physics != null) physics.forceTeleport(physics.position) }
        attachment::vehicle.observe(this) {
            if (it != null) {
                oldAttachBlock = null
                teleportInterp = 0
                data[ATTACH_FACE_DATA] = Directions.DOWN
            } else if (physics != null) {
                oldAttachBlock = physics.positionInfo.position
                bodyYaw = 0.0f
                oldBodyYaw = 0.0f
            }
        }
    }

    /** Position setter (entity/mob-client-ticks 36). */
    override fun createPhysics() = object : LivingEntityPhysics<Shulker>(this@Shulker) {
        override fun forceTeleport(position: Vec3d) {
            val previous = positionInfo.position
            super.forceTeleport(if (entity.attachment.vehicle == null) Vec3d(position.x.floor + 0.5, (position.y + 0.5).floor.toDouble(), position.z.floor + 0.5) else position)
            moved(previous, positionInfo.position)
        }
    }

    private fun moved(previous: BlockPosition, current: BlockPosition) {
        if (age == 0 || previous == current) return
        data[PEEK_DATA] = 0.toByte()
        if (attachment.vehicle != null || current == oldAttachBlock) return
        oldAttachBlock = previous
        teleportInterp = 6
        physics.resetOldPosition()
        if (renderInfo != null) renderInfo.snapPosition(physics.position)
    }

    /** The block the teleport interpolation starts from, while it runs. */
    val renderStart: BlockPosition? get() = oldAttachBlock?.takeIf { teleportInterp > 0 }

    /** Render offset of the teleport interpolation. */
    fun renderOffset(partial: Float): Vec3d? {
        val old = oldAttachBlock ?: return null
        if (teleportInterp <= 0) return null
        val current = physics.positionInfo.position
        val s = (teleportInterp - partial) / 6.0f
        val scale = (s * s * sizeScale).toDouble()
        return Vec3d(-(current.x - old.x) * scale, -(current.y - old.y) * scale, -(current.z - old.z) * scale)
    }

    private fun push(old: AABB, amount: Float) {
        val box = physics.aabb ?: return
        val direction = attachmentFace.inverted.vectord
        fun range(k: Double, oldMin: Double, oldMax: Double, min: Double, max: Double) = if (k > 0.0) oldMax to max else if (k < 0.0) min to oldMin else min to max
        val (minX, maxX) = range(direction.x, old.min.x, old.max.x, box.min.x, box.max.x)
        val (minY, maxY) = range(direction.y, old.min.y, old.max.y, box.min.y, box.max.y)
        val (minZ, maxZ) = range(direction.z, old.min.z, old.max.z, box.min.z, box.max.z)
        val area = AABB(minX, minY, minZ, maxX, maxY, maxZ)
        val movement = direction * amount.toDouble()
        val root = attachment.getRootVehicle()
        for (entity in session.world.entities) {
            if (entity is Shulker || entity.noPhysics || entity.physics.aabb?.intersects(area) != true) continue
            if (entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR) continue
            if (root != null && entity.attachment.getRootVehicle() === root) continue
            entity.physics.move(movement, true)
        }
    }

    private var reportedFace = attachmentFace
    private var reportedPeek = peekAmount
    private var reportedPose = pose
    private var reportedScale = sizeScale

    private fun updateReported() {
        val scale = sizeScale
        if (peekAmount == reportedPeek && pose == reportedPose && scale == reportedScale) return
        reportedPeek = peekAmount
        reportedPose = pose
        reportedScale = scale
        reportedFace = attachmentFace
    }

    val heightFactor: Float
        get() {
            updateReported()
            return if (reportedFace == Directions.DOWN && peekAmount > 0.0f) 1.0f + peekAmount else 1.0f
        }

    override val dimensions: Vec2f
        get() {
            if (pose == Poses.SLEEPING) return super.dimensions
            val base = Vec2f(type.width, type.height) * sizeScale
            return Vec2f(base.x, base.y * heightFactor)
        }

    override val eyeHeight: Float
        get() {
            if (pose == Poses.SLEEPING) return super.eyeHeight
            updateReported()
            return if (reportedFace == Directions.DOWN) dimensions.y * 0.5f else type.eyeHeight * sizeScale
        }

    override val defaultAABB: AABB
        get() {
            val size = sizeScale.toDouble()
            val q = (0.5f - 0.5f * tableSine(((0.5f + peekAmount) * Math.PI.toFloat()).toDouble())).toDouble()
            val face = attachmentFace
            val half = size / 2.0
            return when (face.axis) {
                org.libreblock.data.Axes.Y -> {
                    if (face == Directions.DOWN) AABB(-half, 0.0, -half, half, size * (1.0 + q), half)
                    else AABB(-half, -size * q, -half, half, size, half)
                }
                org.libreblock.data.Axes.X -> {
                    val axisMin = if (face == Directions.WEST) -half else -half - size * q
                    val axisMax = if (face == Directions.WEST) half + size * q else half
                    AABB(axisMin, 0.0, -half, axisMax, size, half)
                }
                org.libreblock.data.Axes.Z -> {
                    val axisMin = if (face == Directions.NORTH) -half else -half - size * q
                    val axisMax = if (face == Directions.NORTH) half + size * q else half
                    AABB(-half, 0.0, axisMin, half, size, axisMax)
                }
            }
        }

    /** Shulker client tick (entity/mob-client-ticks 36). */
    override fun tick() {
        super.tick()
        oldPeekAmount = peekAmount
        val target = peek * 0.01f
        peekAmount = when {
            peekAmount < target -> minOf(peekAmount + 0.05f, target)
            peekAmount > target -> maxOf(peekAmount - 0.05f, target)
            else -> target
        }
        if (peekAmount != oldPeekAmount) {
            val old = physics.aabb
            physics.forceTeleport(physics.position)
            refreshDimensions()
            val push = (lid(peekAmount) - lid(oldPeekAmount)) * sizeScale
            if (push > 0.0f && old != null) push(old, push)
        }
        if (teleportInterp > 0) teleportInterp-- else oldAttachBlock = null
    }

    companion object : EntityFactory<Shulker> {
        override val identifier = minecraft("shulker")
        private val ATTACH_FACE_DATA = EntityDataField("SHULKER_ATTACH_FACE")
        private val ATTACH_POSITION_DATA = EntityDataField("SHULKER_ATTACHMENT_POSITION")
        private val PEEK_DATA = EntityDataField("SHULKER_PEEK")
        private val COLOR_DATA = EntityDataField("SHULKER_COLOR")

        private fun lid(peek: Float) = 0.5f - VanillaMath.sin((0.5f + peek) * VanillaMath.PI) * 0.5f

        fun tableSine(x: Double): Float {
            val index = ((kotlin.math.abs(x) * 10430.378350470453) + 0.5).toLong().toInt() and 0xFFFF
            val value = when (index) {
                0 -> 0.0f
                16384 -> 1.0f
                32768 -> 0.0f
                49152 -> -1.0f
                else -> kotlin.math.sin(index / 10430.378350470453).toFloat()
            }
            return if (x < 0.0) -value else value
        }


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Shulker {
            return Shulker(session, entityType, data, position, rotation)
        }
    }
}
