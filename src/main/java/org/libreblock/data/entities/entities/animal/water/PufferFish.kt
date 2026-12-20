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
package org.libreblock.data.entities.entities.animal.water

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class PufferFish(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractFish(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val puffState: Int
        get() = data.get(PUFF_STATE_DATA, 0)

    val sizeFactor: Float
        get() = when (puffState) {
            0 -> 0.5f
            1 -> 0.7f
            else -> 1.0f
        }

    override val dimensions: Vec2f
        get() = if (pose == Poses.SLEEPING) super.dimensions else Vec2f(type.width, type.height) * sizeFactor * sizeScale

    override val eyeHeight: Float
        get() = if (pose == Poses.SLEEPING) super.eyeHeight else type.eyeHeight * sizeFactor * sizeScale


    init {
        data.observe<Any>(PUFF_STATE_DATA) { refreshDimensions() }
    }

    companion object : EntityFactory<PufferFish> {
        override val identifier = minecraft("pufferfish")
        private val PUFF_STATE_DATA = EntityDataField("PUFFERFISH_PUFF_STATE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): PufferFish {
            return PufferFish(session, entityType, data, position, rotation)
        }
    }
}
