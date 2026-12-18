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

package org.libreblock.gui.rendering.camera.view.person

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.view.CameraView
import org.libreblock.input.camera.MovementInputActions
import org.libreblock.input.camera.PlayerMovementInput
import kotlin.time.Duration

interface PersonView : CameraView {
    val camera: Camera

    /** Spec rendering/camera rules 8 to 11 and 20: the camera entity's interpolated eye and view rotation. */
    fun place(detached: Boolean): Pair<Vec3d, EntityRotation> {
        val entity = camera.context.requireSession().camera.entity
        val ticker = camera.ticker
        val partial = CameraPlacement.partial(entity.isFrozen, ticker.partial)
        val eye = ticker.eye(partial).toDouble()
        val position = minecart(entity, eye) ?: entity.renderInfo.position.plus(y = eye)
        val rotation = when (entity) {
            is LocalPlayerEntity -> CameraPlacement.rotation(partial, entity.physics.oldRotation, entity.physics.rotation)
            is LivingEntity -> EntityRotation(CameraPlacement.headYaw(partial, entity.oldHeadYaw, entity.physics.headYaw), entity.renderInfo.rotation.pitch)
            else -> entity.renderInfo.rotation
        }
        if (detached || entity !is LivingEntity || !entity.isSleeping) return Pair(position, rotation)
        val yaw = entity.bedFacing?.let { BED_YAW[it] }
        return Pair(CameraPlacement.sleeping(position), CameraPlacement.sleeping(yaw))
    }

    /** Rule 10: riding a minecart of the new movement that has a pending interpolation step. */
    private fun minecart(entity: Entity, eye: Double): Vec3d? {
        val cart = entity.attachment.vehicle as? AbstractMinecart ?: return null
        if (!cart.experimental || cart.track.isEmpty()) return null
        val position = cart.physics.position
        val attachment = EntityAttachments.rotate(entity.vehicleAttachment(cart), entity.physics.rotation.yaw)
        return CameraPlacement.minecart(cart.trackLerp(entity.renderInfo.partial(now())).position, position + cart.passengerAttachment(entity), position, attachment, eye)
    }

    override fun onInput(input: PlayerMovementInput, actions: MovementInputActions, delta: Duration) {
        val isCamera = camera.context.requireSession().camera.entity is LocalPlayerEntity
        val player = camera.context.requireSession().player

        player.input = if (isCamera) input else PlayerMovementInput()

        val inputActions = player.inputActions
        if (isCamera) {
            player.inputActions = MovementInputActions(
                toggleFly = inputActions.toggleFly || actions.toggleFly,
                startElytraFly = inputActions.startElytraFly || actions.startElytraFly,
            )
        }
    }

    fun handleMouse(delta: Vec2f): EntityRotation? {
        val entity = camera.context.requireSession().camera.entity
        if (entity !is LocalPlayerEntity) {
            return null
        }
        return turn(entity, camera.context.input.cameraInput.calculateRotation(delta, entity.physics.rotation))
    }

    companion object {

        /** Mouse turn to [rotation]; the previous rotation moves by the same change (rendering/camera 10, other/gaps-11 statement 2). */
        fun turn(entity: LocalPlayerEntity, rotation: EntityRotation): EntityRotation {
            val previous = entity.physics.rotation
            entity.physics.forceSetRotation(rotation)
            val old = entity.physics.oldRotation
            entity.physics.oldRotation = EntityRotation(old.yaw + (rotation.yaw - previous.yaw), old.pitch + (rotation.pitch - previous.pitch))
            (entity.attachment.vehicle as? Boat)?.clampView(entity)
            return entity.physics.rotation
        }

        val BED_YAW = mapOf(Directions.SOUTH to 0.0f, Directions.WEST to 90.0f, Directions.NORTH to 180.0f, Directions.EAST to 270.0f)
    }
}
