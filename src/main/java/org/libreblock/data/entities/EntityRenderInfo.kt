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

package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.math.interpolation.FloatInterpolation.interpolateLinear
import org.libreblock.data.Tickable
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil

class EntityRenderInfo(private val entity: Entity) : Tickable {
    private var position0 = Vec3d.EMPTY
    private var position1 = entity.physics.position
    private var defaultAABB = entity.defaultAABB


    private var eyeHeight0 = 0.0f
    private var eyeHeight1 = eyeHeight0

    var position: Vec3d = position1
        private set
    val previousPosition: Vec3d get() = position0
    val currentPosition: Vec3d get() = position1
    var eyePosition: Vec3d = position
        private set
    var cameraAABB: AABB? = defaultAABB
        private set

    private var rotation0 = EntityRotation.EMPTY
    private var rotation1 = entity.physics.rotation
    var rotation: EntityRotation = rotation1
        private set
    val currentRotation: EntityRotation get() = rotation1

    init {
        interpolateAABB(true)
    }


    /** The offset of a passenger of an experimental minecart that [position] includes (entity/interpolation-tracking 27d). */
    var passengerOffset: Vec3d = Vec3d.EMPTY
        private set

    private fun trackOffset(partial: Float): Vec3d? {
        val cart = entity.attachment.vehicle.nullCast<AbstractMinecart>() ?: return null
        val step = cart.trackStep(partial) ?: return null
        return step.position - Vec3dUtil.interpolateLinear(partial.toDouble(), cart.physics.oldPosition, cart.physics.position)
    }

    private fun interpolatePosition(delta: Float) {
        val position1 = this.position1
        val eyeHeight1 = this.eyeHeight1
        val offset = trackOffset(delta)
        passengerOffset = offset ?: Vec3d.EMPTY

        if (offset == null && position == position1 && position0 == position1 && eyeHeight0 == eyeHeight1) {
            interpolateAABB(false)
            return
        }

        position = Vec3dUtil.interpolateLinear(delta.toDouble(), position0, position1).let { if (offset == null) it else it + offset }
        eyePosition = position.plus(y = interpolateLinear(delta, eyeHeight0, eyeHeight1).toDouble())
        interpolateAABB(true)
    }

    private fun interpolateAABB(force: Boolean) {
        val defaultAABB = entity.defaultAABB
        if (!force && this.defaultAABB === defaultAABB) {
            return
        }
        cameraAABB = defaultAABB?.let { it + position }
    }

    private fun interpolateRotation(delta: Float) {
        val rotation1 = this.rotation1
        val rotation0 = this.rotation0
        if (rotation == rotation1 && rotation0 == rotation1) {
            return
        }
        // a previous angle that is not finite must not reach the current one
        rotation = if (delta >= 1.0f) rotation1 else EntityRotation(EntityAngles.lerpAngle(delta, rotation0.yaw, rotation1.yaw), interpolateLinear(delta, rotation0.pitch, rotation1.pitch))
    }

    var partial = 0.0f
        private set

    /** The entity partial tick of the current frame, without drawing. */
    fun partial() = entity.session.ticker.timer.entity(entity.isFrozen)

    /** [position] of this frame for others that refer to this entity: [position] itself only moves while this entity is drawn. */
    fun interpolatedPosition(): Vec3d {
        if (entity.age == 0) return entity.physics.position
        val partial = partial()
        val frozen = entity.isFrozen
        val position = Vec3dUtil.interpolateLinear(partial.toDouble(), if (frozen) entity.physics.oldPosition else position0, if (frozen) entity.physics.position else position1)
        return trackOffset(partial)?.let { position + it } ?: position
    }

    /** [eyePosition] of this frame, see [interpolatedPosition]. */
    fun interpolatedEyePosition() = interpolatedPosition().plus(y = interpolateLinear(partial(), eyeHeight0, eyeHeight1).toDouble())

    /** Takes the frame's partial tick and interpolates between the old and current values. */
    fun draw() {
        if (entity.age == 0) entity.physics.resetOldPosition()
        if (entity.isFrozen || entity.age == 0) sync()
        partial = partial()
        interpolatePosition(partial)
        interpolateRotation(partial)
    }

    /** Takes the old and current position and rotation from the physics. */
    fun sync() {
        val physics = entity.physics
        position0 = physics.oldPosition
        position1 = physics.position
        rotation0 = physics.oldRotation
        rotation1 = physics.rotation
    }

    private fun tickEyeHeight() {
        val eyeHeight = entity.eyeHeight
        if (eyeHeight0 == eyeHeight && eyeHeight1 == eyeHeight) return

        eyeHeight0 = eyeHeight1
        eyeHeight1 = eyeHeight
    }

    fun snapPosition(position: Vec3d) {
        position0 = position
        position1 = position
        this.position = position
        eyePosition = position.plus(y = eyeHeight1.toDouble())
        interpolateAABB(true)
    }

    override fun tick() {
        sync()
        tickEyeHeight()
    }

    fun reset() {
        val position = entity.physics.position
        val eyeHeight = entity.eyeHeight
        val rotation = entity.physics.rotation
        position0 = position
        position1 = position
        this.position = position
        eyeHeight0 = eyeHeight
        eyeHeight1 = eyeHeight
        eyePosition = position.plus(y = eyeHeight.toDouble())
        rotation0 = rotation
        rotation1 = rotation
        this.rotation = rotation
        interpolateAABB(true)
    }
}
