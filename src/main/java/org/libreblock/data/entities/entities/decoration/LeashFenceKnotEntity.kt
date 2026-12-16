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
package org.libreblock.data.entities.entities.decoration

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.floor

class LeashFenceKnotEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : HangingEntity(session, entityType, data, position, rotation) {

    override fun rendersAt(distance2: Double, viewScale: Double) = distance2 < 1024.0

    override fun createPhysics() = object : EntityPhysics<LeashFenceKnotEntity>(this@LeashFenceKnotEntity) {
        override fun forceTeleport(position: Vec3d) = super.forceTeleport(Vec3d(floor(position.x) + 0.5, floor(position.y) + 0.375, floor(position.z) + 0.5))
    }

    override fun refreshDimensions() = Unit

    companion object : EntityFactory<LeashFenceKnotEntity> {
        override val identifier = minecraft("leash_knot")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): LeashFenceKnotEntity {
            return LeashFenceKnotEntity(session, entityType, data, position, rotation)
        }
    }
}
