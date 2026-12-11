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
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class TNTMinecart(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractMinecart(session, entityType, data, position, rotation) {
    override fun handleEvent(id: Int): Boolean {
        when (id) {
            70 -> fuse = 80
            else -> return super.handleEvent(id)
        }
        return true
    }

    var fuse = -1

    override fun tick() {
        super.tick()
        if (fuse <= 0) return
        fuse--
        particle(SMOKE, physics.position.plus(y = 0.5))
    }


    override val defaultBlock
        get() = session.registries.block[minecraft("tnt")]?.states?.default

    companion object : EntityFactory<TNTMinecart> {
        private val SMOKE = minecraft("smoke")
        override val identifier = minecraft("tnt_minecart")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): TNTMinecart {
            return TNTMinecart(session, entityType, data, position, rotation)
        }
    }
}
