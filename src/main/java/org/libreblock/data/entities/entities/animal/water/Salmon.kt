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

class Salmon(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractSchoolingFish(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val size: Int
        get() = data.get(SIZE_DATA, 1).coerceIn(0, 2)

    val sizeFactor: Float
        get() = when (size) {
            0 -> 0.5f
            2 -> 1.5f
            else -> 1.0f
        }

    override val dimensions: Vec2f
        get() = if (pose == Poses.SLEEPING) super.dimensions else Vec2f(type.width, type.height) * sizeFactor * sizeScale

    override val eyeHeight: Float
        get() = if (pose == Poses.SLEEPING) super.eyeHeight else type.eyeHeight * sizeFactor * sizeScale

    init {
        data.observe<Any>(SIZE_DATA) { refreshDimensions() }
    }

    companion object : EntityFactory<Salmon> {
        override val identifier = minecraft("salmon")
        private val SIZE_DATA = EntityDataField("SALMON_SIZE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Salmon {
            return Salmon(session, entityType, data, position, rotation)
        }
    }
}
