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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityEffects.randomX
import org.libreblock.data.entities.EntityEffects.randomY
import org.libreblock.data.entities.EntityEffects.randomZ
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class GlowSquid(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Squid(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val darkTicksRemaining: Int
        get() = data.get(DARK_TICKS_REMAINING_DATA, 0)


    /** Glow squid client movement step (entity/mob-client-ticks 22). */
    override fun movementStep() {
        super.movementStep()
        val dark = darkTicksRemaining
        if (dark > 0) data[DARK_TICKS_REMAINING_DATA] = dark - 1
        particle(GLOW, Vec3d(randomX(0.6), randomY(), randomZ(0.6)))
    }

    companion object : EntityFactory<GlowSquid> {
        private val GLOW = minecraft("glow")
        override val identifier = minecraft("glow_squid")
        private val DARK_TICKS_REMAINING_DATA = EntityDataField("GLOW_SQUID_DARK_TICKS_REMAINING")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): GlowSquid {
            return GlowSquid(session, entityType, data, position, rotation)
        }
    }
}
