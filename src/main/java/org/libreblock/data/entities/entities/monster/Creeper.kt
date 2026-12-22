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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.mutedSound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Creeper(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val fuseState: Int
        get() = data.get(FUSE_STATE_DATA, -1)

    @get:SynchronizedEntityData
    val isCharged: Boolean
        get() = data.getBoolean(IS_CHARGED_DATA, false)

    @get:SynchronizedEntityData
    val isIgnited: Boolean
        get() = data.getBoolean(IS_IGNITED_DATA, false)


    var swell = 0
    var oldSwell = 0

    fun swelling(partial: Float) = EntityAngles.lerp(partial, oldSwell.toFloat(), swell.toFloat()) / 28.0f

    /** Creeper client tick (entity/mob-client-ticks 32). */
    override fun tick() {
        if (isAlive) {
            oldSwell = swell
            if (isIgnited) data[FUSE_STATE_DATA] = 1
            if (fuseState > 0 && swell == 0) mutedSound()
            swell = (swell + fuseState).coerceIn(0, MAX_SWELL)
        }
        super.tick()
    }

    companion object : EntityFactory<Creeper> {
        const val MAX_SWELL = 30
        override val identifier = minecraft("creeper")
        private val FUSE_STATE_DATA = EntityDataField("CREEPER_STATE")
        private val IS_CHARGED_DATA = EntityDataField("CREEPER_IS_CHARGED")
        private val IS_IGNITED_DATA = EntityDataField("CREEPER_IS_IGNITED")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Creeper {
            return Creeper(session, entityType, data, position, rotation)
        }
    }
}
