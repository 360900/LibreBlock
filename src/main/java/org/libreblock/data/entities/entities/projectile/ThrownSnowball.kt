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
package org.libreblock.data.entities.entities.projectile

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.itemData
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession

class ThrownSnowball(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : ThrowableItemProjectile(session, entityType, data, position, rotation) {
    override fun handleEvent(id: Int): Boolean {
        if (id != 3) return true
        val data = itemData(item ?: throw PacketHandleException(IllegalStateException("Entity event 3 for $type without an item")))
        repeat(8) { particle(EntityEffects.ITEM, physics.position, data = data) }
        return true
    }


    override val defaultItemType: ResourceLocation
        get() = DEFAULT_ITEM

    companion object : EntityFactory<ThrownSnowball> {
        private val DEFAULT_ITEM = minecraft("snowball")
        override val identifier = minecraft("snowball")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ThrownSnowball {
            return ThrownSnowball(session, entityType, data, position, rotation)
        }
    }
}
