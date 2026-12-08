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

package org.libreblock.gui.rendering.particle.types.render.texture.simple.suspend

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.particle.ParticleFactory
import org.libreblock.protocol.network.session.play.PlaySession

class HappyVillagerParticle(session: PlaySession, position: Vec3d, velocity: MVec3d, data: ParticleData? = null) : SuspendParticle(session, position, velocity, data) {

    init {
        color = ChatColors.WHITE
    }

    companion object : ParticleFactory<HappyVillagerParticle> {
        override val identifier = minecraft("happy_villager")

        override fun build(session: PlaySession, position: Vec3d, velocity: MVec3d, data: ParticleData): HappyVillagerParticle {
            return HappyVillagerParticle(session, position, velocity, data)
        }
    }
}
