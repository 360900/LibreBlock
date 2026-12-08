/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.modding.event.events

import org.libreblock.data.entities.entities.Entity
import org.libreblock.modding.event.events.session.play.PlaySessionEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.entity.player.CameraS2CP

/**
 * Fired when the player should spectate an entity
 */
class EntitySpectateEvent(
    session: PlaySession,
    val entity: Entity,
) : PlaySessionEvent(session) {

    constructor(session: PlaySession, packet: CameraS2CP) : this(session, session.world.entities[packet.entityId]!!)
}
