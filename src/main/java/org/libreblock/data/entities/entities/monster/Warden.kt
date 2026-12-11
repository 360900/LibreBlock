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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Warden(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Mob(session, entityType, data, position, rotation) {
    var roarAnimation = false
    var attacking = false
        private set
    var tendrilAnimation = 0
        private set
    var sonicBoomAnimation = false
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            4 -> {
                roarAnimation = false
                attacking = true
            }

            61 -> tendrilAnimation = 10
            62 -> sonicBoomAnimation = true
            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val anger: Int
        get() = data.get(ANGER_DATA, 0)

    override val dimensions: Vec2f
        get() = if (pose == Poses.DIGGING || pose == Poses.EMERGING) Vec2f(type.width, 1.0f) else super.dimensions

    override val eyeHeight: Float
        get() = if (pose == Poses.DIGGING || pose == Poses.EMERGING) 0.85f else super.eyeHeight


    companion object : EntityFactory<Warden> {
        override val identifier = minecraft("warden")
        private val ANGER_DATA = EntityDataField("WARDEN_ANGER")
        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Warden {
            return Warden(session, entityType, data, position, rotation)
        }
    }
}
