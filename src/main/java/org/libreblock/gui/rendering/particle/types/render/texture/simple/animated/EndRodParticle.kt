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

package org.libreblock.gui.rendering.particle.types.render.texture.simple.animated

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.gui.rendering.particle.ParticleFactory
import org.libreblock.protocol.network.session.play.PlaySession

class EndRodParticle(session: PlaySession, position: Vec3d, velocity: MVec3d, data: ParticleData? = null) : AnimatedParticle(session, position, 0.0125f, data) {

    init {
        this.velocity(velocity)

        this.scale *= 0.75f
        this.maxAge = 60 + random.nextInt(12)

        targetColor = 15916745.rgb()
    }

    companion object : ParticleFactory<EndRodParticle> {
        override val identifier = minecraft("end_rod")

        override fun build(session: PlaySession, position: Vec3d, velocity: MVec3d, data: ParticleData): EndRodParticle {
            return EndRodParticle(session, position, velocity, data)
        }
    }
}
