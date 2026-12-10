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
package org.libreblock.data.entities.entities.animal.horse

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

open class Camel(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractHorse(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val dashing: Boolean
        get() = data.get(DASHING_DATA, false)

    @get:SynchronizedEntityData
    val lastPoseTick: Long
        get() = data.get(LAST_POSE_TICK_DATA, 0L)

    override val dimensions: Vec2f
        get() = when {
            isBabyForSize && pose == Poses.SITTING -> BABY_SITTING * sizeScale
            isBabyForSize -> super.dimensions
            pose == Poses.SITTING -> SITTING * sizeScale
            else -> super.dimensions
        }

    override val eyeHeight: Float
        get() = when {
            isBabyForSize && pose == Poses.SITTING -> BABY_SITTING_EYE * sizeScale
            isBabyForSize -> super.eyeHeight
            pose == Poses.SITTING -> SITTING_EYE * sizeScale
            else -> super.eyeHeight
        }


    companion object : EntityFactory<Camel> {
        override val identifier = minecraft("camel")
        private val DASHING_DATA = EntityDataField("DASHING")
        private val LAST_POSE_TICK_DATA = EntityDataField("LAST_POSE_TICK")
        private val SITTING = Vec2f(1.7f, 0.94500005f)
        private val SITTING_EYE = 0.845f
        private val BABY_SITTING = Vec2f(0.95f, 0.425f)
        private val BABY_SITTING_EYE = 0.41f


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Camel {
            return Camel(session, entityType, data, position, rotation)
        }
    }
}
