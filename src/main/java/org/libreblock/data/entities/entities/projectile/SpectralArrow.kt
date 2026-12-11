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
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.protocol.network.session.play.PlaySession

class SpectralArrow(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractArrow(session, entityType, data, position, rotation) {
    override fun tick() {
        super.tick()
        if (!inGround) particle(EFFECT, physics.position, data = session.registries.particleType[EFFECT]?.let { CodecParticleData(it, mapOf("color" to -1, "power" to 1.0f)) })
    }



    companion object : EntityFactory<SpectralArrow> {
        private val EFFECT = minecraft("effect")
        override val identifier = minecraft("spectral_arrow")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): SpectralArrow {
            return SpectralArrow(session, entityType, data, position, rotation)
        }
    }
}
