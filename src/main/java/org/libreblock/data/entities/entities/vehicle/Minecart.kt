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
package org.libreblock.data.entities.entities.vehicle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession

class Minecart(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractMinecart(session, entityType, data, position, rotation) {
    /** View rotation (entity/interpolation-tracking 40b). */
    var rotationOffset = 0.0f
    var playerRotationOffset = 0.0f
    private var before = Vec3d.EMPTY
    private var yawBefore = 0.0f

    override fun preTick() {
        before = physics.position
        yawBefore = physics.rotation.yaw
        super.preTick()
    }

    override fun postTick() {
        super.postTick()
        if (Vec3dUtil.distance2(before, physics.position) <= MOVED * MOVED) return
        rotationOffset = (rotationOffset + ((physics.rotation.yaw.toDouble() - yawBefore.toDouble()) % 360.0).toFloat()) % 360.0f
    }

    /** Use by the local player without secondary use. */
    fun use() {
        if (attachment.passengers.isEmpty()) playerRotationOffset = rotationOffset
    }

    override fun couple(passenger: Entity) {
        if (!experimental || passenger !is LocalPlayerEntity || !passenger.rotateWithMinecart) return
        val next = EntityAngles.lerpAngle(0.5, playerRotationOffset.toDouble(), rotationOffset.toDouble()).toFloat()
        val rotation = passenger.physics.rotation
        passenger.physics.forceSetRotation(EntityRotation(rotation.yaw - (next - playerRotationOffset), rotation.pitch))
        playerRotationOffset = next
    }


    companion object : EntityFactory<Minecart> {
        override val identifier = minecraft("minecart")
        const val MOVED = 0.01


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Minecart {
            return Minecart(session, entityType, data, position, rotation)
        }
    }
}
