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
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.AbstractGolem
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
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
    val color: RGBColor
        get() {
            val id = data.get(COLOR_DATA, 16)
            if (id < 0) return DyeColors.WHITE.rgb
            return DyeColors.VALUES.getOrNull(id)?.rgb ?: DyeColors.PURPLE.rgb
        }

    var peekAmount = 0.0f
        private set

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

    override val dimensions: Vec2f
        get() {
            updateReported()
            val base = Vec2f(type.width, type.height) * sizeScale
            if (reportedFace == Directions.DOWN && peekAmount > 0.0f) return Vec2f(base.x, base.y * (1.0f + peekAmount))
            return base
        }

    override val eyeHeight: Float
        get() {
            updateReported()
            return if (reportedFace == Directions.DOWN) dimensions.y * 0.5f else type.eyeHeight * sizeScale
        }

    override val defaultAABB: AABB
        get() {
            val size = sizeScale.toDouble()
            val q = 0.5 - 0.5 * tableSine(((0.5f + peekAmount) * Math.PI.toFloat()).toDouble())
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

    override fun tick() {
        super.tick()
        val target = peek * 0.01f
        peekAmount = when {
            peekAmount < target -> minOf(peekAmount + 0.05f, target)
            peekAmount > target -> maxOf(peekAmount - 0.05f, target)
            else -> target
        }
    }


    companion object : EntityFactory<Shulker> {
        override val identifier = minecraft("shulker")
        private val ATTACH_FACE_DATA = EntityDataField("SHULKER_ATTACH_FACE")
        private val ATTACH_POSITION_DATA = EntityDataField("SHULKER_ATTACHMENT_POSITION")
        private val PEEK_DATA = EntityDataField("SHULKER_PEEK")
        private val COLOR_DATA = EntityDataField("SHULKER_COLOR")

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
