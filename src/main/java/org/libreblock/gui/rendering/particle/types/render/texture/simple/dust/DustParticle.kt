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

package org.libreblock.gui.rendering.particle.types.render.texture.simple.dust

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.particle.ParticleFactory
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class DustParticle(session: PlaySession, position: Vec3d, velocity: MVec3d, data: DustParticleData) : AbstractDustParticle(session, position, velocity, data) {

    companion object : ParticleFactory<DustParticle> {
        override val identifier = minecraft("dust")

        override fun build(session: PlaySession, position: Vec3d, velocity: MVec3d, data: ParticleData): DustParticle {
            return DustParticle(session, position, velocity, data.nullCast<DustParticleData>() ?: DustParticleData(ChatColors.WHITE, 1.0f, data.type))
        }

        override fun read(session: Session, buffer: PlayInByteBuffer, type: ParticleType): ParticleData {
            return DustParticleData.read(buffer, type)
        }
    }
}
