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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.projectile.AbstractHurtingProjectile
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession

@Deprecated("TODO")
class WindCharge(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractHurtingProjectile(session, entityType, data, position, rotation) {
    override val liquidInertia: Float get() = 1.0f
    override val airInertia: Float get() = 1.0f
    override val trail: ResourceLocation? get() = null

    init {
        power = 0.0
    }


    override val defaultAABB: AABB
        get() {
            val half = dimensions.x / 2.0
            val minY = (-0.15f).toDouble()
            return AABB(-half, minY, -half, half, minY + 0.3125, half)
        }

    companion object : EntityFactory<WindCharge> {
        override val identifier = minecraft("wind_charge")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): WindCharge {
            return WindCharge(session, entityType, data, position, rotation)
        }
    }
}
