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

package org.libreblock.data.entities.entities.player

import org.libreblock.data.entities.entities.EntityDistanceGates
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class RemotePlayerEntity(
    session: PlaySession,
    entityType: EntityType,
    data: EntityData,
    position: Vec3d = Vec3d.EMPTY,
    rotation: EntityRotation = EntityRotation.EMPTY,
    additional: PlayerAdditional,
) : PlayerEntity(session, entityType, data, position, rotation, additional) {
    init {
        // Until the first tick.
        noPhysics = true
    }

    private var velocityTarget = Vec3d.EMPTY

    override fun preTick() {
        noPhysics = isSpectator
        tickCloak()
        super.preTick()
    }

    override fun rendersAt(distance2: Double, viewScale: Double) = EntityDistanceGates.far(distance2, averageEdge, viewScale)
    private var velocitySteps = 0

    override fun setVelocityFromPacket(velocity: Vec3d) {
        velocityTarget = velocity
        velocitySteps = VELOCITY_STEPS
    }

    fun tickVelocityLerp() {
        if (velocitySteps <= 0) return
        val velocity = physics.velocity
        velocity += (velocityTarget - velocity.unsafe) / velocitySteps.toDouble()
        velocitySteps--
    }

    companion object : EntityFactory<PlayerEntity> {
        const val VELOCITY_STEPS = 3
        override val identifier get() = PlayerEntity.identifier

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): PlayerEntity? {
            throw IllegalAccessError("Player requires uuid!")
        }

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation, uuid: UUID?): RemotePlayerEntity? {
            val additional = session.tabList.exclusive {
                session.tabList.uuid[uuid]?.let { PlayerAdditional(it.name, ping = it.ping, displayName = it.displayName) }
            }
            if (additional == null) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Player $uuid is not in the player list" }
                return null
            }
            return RemotePlayerEntity(session, entityType, data, position, rotation, additional)
        }
    }
}
