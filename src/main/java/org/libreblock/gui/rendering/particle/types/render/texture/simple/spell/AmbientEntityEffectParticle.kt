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

package org.libreblock.gui.rendering.particle.types.render.texture.simple.spell

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.particle.ParticleFactory
import org.libreblock.protocol.network.session.play.PlaySession

class AmbientEntityEffectParticle(session: PlaySession, position: Vec3d, color: RGBAColor, data: ParticleData? = null) : SpellParticle(session, position, MVec3d(color.red, color.green, color.blue), data) {

    init {
        this.color = color.with(alpha = 0.15f)
    }

    companion object : ParticleFactory<AmbientEntityEffectParticle> {
        override val identifier = minecraft("ambient_entity_effect")

        override fun build(session: PlaySession, position: Vec3d, velocity: MVec3d, data: ParticleData): AmbientEntityEffectParticle {
            return AmbientEntityEffectParticle(session, position, color = RGBAColor(velocity.x.toFloat(), velocity.y.toFloat(), velocity.z.toFloat()), data)
        }
    }
}
